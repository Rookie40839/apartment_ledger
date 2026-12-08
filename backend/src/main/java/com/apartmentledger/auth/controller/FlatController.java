package com.apartmentledger.auth.controller;

import com.apartmentledger.auth.dto.*;
import com.apartmentledger.auth.service.FlatService;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Controller for managing flat units within a society.
 * Only SUPER_ADMIN and ADMIN roles can manage flats.
 */
@RestController
@RequestMapping(value = "/api/v1/admin/flats", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class FlatController {

    private final FlatService flatService;

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<FlatResponse> createFlat(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @Valid @RequestBody CreateFlatRequest request) {
        FlatResponse response = flatService.createFlat(principal.societyId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<List<FlatResponse>> listFlats(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(flatService.listFlats(principal.societyId(), status));
    }

    @PutMapping("/{flatId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<FlatResponse> updateFlat(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @PathVariable UUID flatId,
            @Valid @RequestBody UpdateFlatRequest request) {
        FlatResponse response = flatService.updateFlat(principal.societyId(), flatId, request);
        return ResponseEntity.ok(response);
    }

    @PutMapping("/{flatId}/residents/{residentId}/deactivate")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Void> deactivateResident(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @PathVariable UUID flatId,
            @PathVariable UUID residentId) {
        flatService.deactivateResident(principal.societyId(), flatId, residentId);
        return ResponseEntity.noContent().build();
    }
}
