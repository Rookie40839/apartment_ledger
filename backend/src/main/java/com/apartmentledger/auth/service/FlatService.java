package com.apartmentledger.auth.service;

import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.auth.dto.*;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.RefreshTokenRepository;
import com.apartmentledger.operations.repository.DeviceTokenRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.exception.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Service for managing flat units within a society.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FlatService {

    private final FlatRepository flatRepository;
    private final ResidentRepository residentRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final DeviceTokenRepository deviceTokenRepository;

    /**
     * Create a new flat in the society.
     */
    @Auditable(module = "PEOPLE", action = "CREATE_FLAT")
    @Transactional
    public FlatResponse createFlat(UUID societyId, CreateFlatRequest request) {
        requireFree(societyId, request.block(), request.flatNumber(), null);

        Flat flat = Flat.builder()
                .societyId(societyId)
                .flatNumber(request.flatNumber())
                .block(request.block())
                .floor(request.floor())
                .status("VACANT")
                .build();
        flat = flatRepository.save(flat);

        log.info("Flat created: {} (society: {})", flat.getFlatNumber(), societyId);

        return toResponse(flat);
    }

    /** Two blocks can each have a flat 101; one block cannot have two. */
    private void requireFree(UUID societyId, String block, String flatNumber, UUID except) {
        if (flatRepository.isTaken(societyId, block, flatNumber, except)) {
            throw new ConflictException("Flat '" + flatNumber + "' already exists in "
                    + (block == null || block.isBlank() ? "this society" : "block " + block.trim()));
        }
    }

    /**
     * List all flats in a society with optional status filter.
     */
    @Transactional(readOnly = true)
    public List<FlatResponse> listFlats(UUID societyId, String statusFilter) {
        List<Flat> flats;
        if (statusFilter != null && !statusFilter.isBlank()) {
            flats = flatRepository.findBySocietyIdAndStatus(societyId, statusFilter);
        } else {
            flats = flatRepository.findBySocietyId(societyId);
        }
        return flats.stream().map(this::toResponse).collect(Collectors.toList());
    }

    private FlatResponse toResponse(Flat flat) {
        List<FlatResponse.FlatResidentSummary> residents = residentRepository.findByFlatId(flat.getId()).stream()
                .map(r -> new FlatResponse.FlatResidentSummary(
                        r.getId(), r.getFullName(), r.getEmail(), r.getAptCode(), r.getOwnershipType(), r.getStatus()))
                .collect(Collectors.toList());

        return new FlatResponse(
                flat.getId(),
                flat.getFlatNumber(),
                flat.getBlock(),
                flat.getFloor(),
                flat.getStatus(),
                flat.getCreatedAt(),
                residents
        );
    }

    /**
     * Update an existing flat.
     */
    @Auditable(module = "PEOPLE", action = "UPDATE_FLAT")
    @Transactional
    public FlatResponse updateFlat(UUID societyId, UUID flatId, UpdateFlatRequest request) {
        Flat flat = flatRepository.findById(flatId)
                .orElseThrow(() -> new ResourceNotFoundException("Flat not found"));
        if (!flat.getSocietyId().equals(societyId)) {
            // Same answer as a missing flat, and what row-level security gives: never confirm the id exists.
            throw new ResourceNotFoundException("Flat not found");
        }

        requireFree(societyId, request.block(), flat.getFlatNumber(), flatId);
        flat.setBlock(request.block());
        flat.setFloor(request.floor());
        flat.setStatus(request.status());
        flat = flatRepository.save(flat);

        log.info("Flat updated: {} (society: {})", flat.getFlatNumber(), societyId);

        return toResponse(flat);
    }

    /**
     * Deactivate a resident in a flat (e.g. on move-out).
     */
    @Auditable(module = "PEOPLE", action = "DEACTIVATE_RESIDENT")
    @Transactional
    public void deactivateResident(UUID societyId, UUID flatId, UUID residentId) {
        com.apartmentledger.auth.entity.Resident resident = residentRepository.findById(residentId)
                .orElseThrow(() -> new ResourceNotFoundException("Resident not found"));

        if (!resident.getSocietyId().equals(societyId) || !resident.getFlatId().equals(flatId)) {
            // 403, not 401: a 401 makes the app treat the admin's session as expired.
            throw new ForbiddenException("Resident does not belong to this flat");
        }

        resident.setStatus("INACTIVE");
        residentRepository.save(resident);
        // A moved-out resident must not stay signed in or keep getting the society's pushes.
        refreshTokenRepository.revokeAllByUserId(residentId);
        deviceTokenRepository.deleteAllByUserId(residentId);
        flatRepository.markVacantIfEmpty(flatId);

        log.info("Resident {} deactivated in flat {}", residentId, flatId);
    }
}
