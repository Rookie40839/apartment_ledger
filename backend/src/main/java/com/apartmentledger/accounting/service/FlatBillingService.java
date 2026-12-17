package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.FlatBillingChange;
import com.apartmentledger.accounting.dto.FlatBillingRequest;
import com.apartmentledger.accounting.dto.FlatBillingResponse;
import com.apartmentledger.accounting.entity.FlatBillingConfig;
import com.apartmentledger.accounting.repository.FlatBillingConfigRepository;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A flat's own maintenance amount (flat_billing_config), read by BillingService.generateBills. It is a
 * history, one row per month the amount changes, so a change for July leaves April to June as they are.
 */
@Service
@RequiredArgsConstructor
public class FlatBillingService {

    private final FlatBillingConfigRepository repository;
    private final FlatRepository flatRepository;

    /** The amount in force this month, or the next one set; empty when the flat uses the society's amount. */
    @Transactional(readOnly = true)
    public Optional<FlatBillingResponse> get(UUID societyId, UUID flatId) {
        requireFlat(societyId, flatId);
        List<FlatBillingConfig> rows = rows(societyId, flatId);
        LocalDate thisMonth = BillingMonths.current();
        return rows.stream().filter(r -> !r.getEffectiveFrom().isAfter(thisMonth)).reduce((a, b) -> b)
                .filter(r -> r.getCustomAmountPaise() != null)
                .or(() -> rows.stream().filter(r -> r.getEffectiveFrom().isAfter(thisMonth) && r.getCustomAmountPaise() != null).findFirst())
                .map(c -> new FlatBillingResponse(c.getFlatId(), c.getCustomAmountPaise(), c.getEffectiveFrom()));
    }

    /** Every change, oldest first. */
    @Transactional(readOnly = true)
    public List<FlatBillingChange> schedule(UUID societyId, UUID flatId) {
        requireFlat(societyId, flatId);
        LocalDate thisMonth = BillingMonths.current();
        return rows(societyId, flatId).stream()
                .map(r -> new FlatBillingChange(r.getEffectiveFrom(), r.getCustomAmountPaise(), r.getEffectiveFrom().isAfter(thisMonth)))
                .toList();
    }

    /** Sets the flat's amount from a month on, until its next change. effectiveFrom must be the 1st, since bills are monthly. */
    @Auditable(module = "ACCOUNTING", action = "SET_FLAT_AMOUNT")
    @Transactional
    public FlatBillingResponse set(UUID societyId, UUID flatId, FlatBillingRequest request) {
        requireFlat(societyId, flatId);
        if (request.customAmountPaise() == null || request.customAmountPaise() <= 0) {
            throw new BadRequestException("customAmountPaise must be greater than zero");
        }
        requireOpenMonth(request.effectiveFrom());
        save(societyId, flatId, request.effectiveFrom(), request.customAmountPaise());
        return new FlatBillingResponse(flatId, request.customAmountPaise(), request.effectiveFrom());
    }

    /**
     * Back to the society's amount from a month on (this month when {@code from} is null). Earlier rows stay
     * as history; changes set for later months go, or they would bring an own amount back.
     */
    @Auditable(module = "ACCOUNTING", action = "END_FLAT_AMOUNT")
    @Transactional
    public void remove(UUID societyId, UUID flatId, LocalDate from) {
        requireFlat(societyId, flatId);
        LocalDate month = from == null ? BillingMonths.current() : from;
        requireOpenMonth(month);
        List<FlatBillingConfig> rows = rows(societyId, flatId);
        rows.stream().filter(r -> r.getEffectiveFrom().isAfter(month)).forEach(repository::delete);
        boolean hasAmount = rows.stream().filter(r -> !r.getEffectiveFrom().isAfter(month)).reduce((a, b) -> b)
                .filter(r -> r.getCustomAmountPaise() != null).isPresent();
        if (hasAmount) {
            save(societyId, flatId, month, null);
        }
    }

    /** Cancels one change that starts after this month. */
    @Auditable(module = "ACCOUNTING", action = "CANCEL_FLAT_AMOUNT_CHANGE")
    @Transactional
    public void cancel(UUID societyId, UUID flatId, LocalDate effectiveFrom) {
        requireFlat(societyId, flatId);
        FlatBillingConfig row = rows(societyId, flatId).stream().filter(r -> r.getEffectiveFrom().equals(effectiveFrom)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("No change starts in that month"));
        if (!effectiveFrom.isAfter(BillingMonths.current())) {
            throw new BadRequestException("This amount is already in use. Set another amount, or go back to the society's amount.");
        }
        repository.delete(row);
    }

    private void save(UUID societyId, UUID flatId, LocalDate month, Long amountPaise) {
        FlatBillingConfig config = rows(societyId, flatId).stream().filter(r -> r.getEffectiveFrom().equals(month)).findFirst()
                .orElseGet(() -> {
                    FlatBillingConfig c = new FlatBillingConfig();
                    c.setSocietyId(societyId);
                    c.setFlatId(flatId);
                    c.setEffectiveFrom(month);
                    return c;
                });
        config.setCustomAmountPaise(amountPaise);
        repository.save(config);
    }

    private List<FlatBillingConfig> rows(UUID societyId, UUID flatId) {
        return repository.findBySocietyIdAndFlatIdOrderByEffectiveFrom(societyId, flatId);
    }

    /** A month that can no longer be billed keeps the amount it had. */
    private static void requireOpenMonth(LocalDate month) {
        if (month == null || month.getDayOfMonth() != 1) {
            throw new BadRequestException("effectiveFrom must be the first day of a month");
        }
        if (month.isBefore(BillingMonths.earliest())) {
            throw new BadRequestException("Choose " + BillingMonths.label(BillingMonths.earliest())
                    + " or later. Bills for earlier months can no longer be made.");
        }
    }

    /** 404 for a flat of another society as well, so ids cannot be probed across societies. */
    private Flat requireFlat(UUID societyId, UUID flatId) {
        return flatRepository.findById(flatId)
                .filter(f -> societyId.equals(f.getSocietyId()))
                .orElseThrow(() -> new ResourceNotFoundException("Flat not found"));
    }
}
