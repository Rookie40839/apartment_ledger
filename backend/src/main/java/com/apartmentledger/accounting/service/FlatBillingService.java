package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.FlatBillingRequest;
import com.apartmentledger.accounting.dto.FlatBillingResponse;
import com.apartmentledger.accounting.entity.FlatBillingConfig;
import com.apartmentledger.accounting.repository.FlatBillingConfigRepository;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/** Per-flat maintenance amount (flat_billing_config), read by BillingService.generateBills. */
@Service
@RequiredArgsConstructor
public class FlatBillingService {

    private final FlatBillingConfigRepository repository;
    private final FlatRepository flatRepository;

    @Transactional(readOnly = true)
    public Optional<FlatBillingResponse> get(UUID societyId, UUID flatId) {
        requireFlat(societyId, flatId);
        return repository.findBySocietyIdAndFlatId(societyId, flatId).map(FlatBillingService::toResponse);
    }

    /** Creates or replaces the flat's custom amount. effectiveFrom must be the 1st, since bills are monthly. */
    @Transactional
    public FlatBillingResponse set(UUID societyId, UUID flatId, FlatBillingRequest request) {
        requireFlat(societyId, flatId);
        if (request.customAmountPaise() == null || request.customAmountPaise() <= 0) {
            throw new BadRequestException("customAmountPaise must be greater than zero");
        }
        if (request.effectiveFrom() == null || request.effectiveFrom().getDayOfMonth() != 1) {
            throw new BadRequestException("effectiveFrom must be the first day of a month");
        }
        FlatBillingConfig config = repository.findBySocietyIdAndFlatId(societyId, flatId).orElseGet(() -> {
            FlatBillingConfig c = new FlatBillingConfig();
            c.setSocietyId(societyId);
            c.setFlatId(flatId);
            return c;
        });
        config.setCustomAmountPaise(request.customAmountPaise());
        config.setEffectiveFrom(request.effectiveFrom());
        return toResponse(repository.save(config));
    }

    /** Removes the custom amount; the flat goes back to the society default for future bills. */
    @Transactional
    public void remove(UUID societyId, UUID flatId) {
        requireFlat(societyId, flatId);
        repository.findBySocietyIdAndFlatId(societyId, flatId).ifPresent(repository::delete);
    }

    /** 404 for a flat of another society as well, so ids cannot be probed across societies. */
    private Flat requireFlat(UUID societyId, UUID flatId) {
        return flatRepository.findById(flatId)
                .filter(f -> societyId.equals(f.getSocietyId()))
                .orElseThrow(() -> new ResourceNotFoundException("Flat not found"));
    }

    private static FlatBillingResponse toResponse(FlatBillingConfig c) {
        return new FlatBillingResponse(c.getFlatId(), c.getCustomAmountPaise(), c.getEffectiveFrom());
    }
}
