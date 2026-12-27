package com.apartmentledger.accounting.service;

import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.accounting.entity.BillingConfig;
import com.apartmentledger.accounting.repository.BillingConfigRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.exception.BadRequestException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** W1: the society's billing settings. Every save is checked here, whichever client sends it. */
@Service
@RequiredArgsConstructor
public class BillingConfigService {

    static final long MAX_PERCENTAGE = 10_000; // basis points: 100%
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final BillingConfigRepository billingConfigRepository;

    @Auditable(module = "SETTINGS", action = "UPDATE_BILLING_SETTINGS")
    @Transactional
    public BillingConfig save(UUID societyId, BillingConfig request) {
        validate(request);
        BillingConfig config = billingConfigRepository.findBySocietyId(societyId).orElseGet(() -> {
            BillingConfig created = new BillingConfig();
            created.setSocietyId(societyId);
            return created;
        });
        boolean hadFee = charges(config);
        LocalDate from = request.getLateFeeEffectiveFrom();
        String message = null;
        if (from == null && charges(request)) {
            // A start date is never lost while a fee is on, so old bills cannot suddenly be charged.
            from = config.getLateFeeEffectiveFrom();
            if (from == null && !hadFee) {
                from = AppTime.today();
                message = "Late fees start today, " + DAY.format(from) + ". Bills due before today will not be charged.";
            } else if (from != null) {
                message = "Late fees still start from " + DAY.format(from) + ". Choose another date to change it.";
            }
        }
        config.setDefaultMaintenancePaise(request.getDefaultMaintenancePaise());
        config.setDueDayOfMonth(request.getDueDayOfMonth());
        config.setLateFeeType(request.getLateFeeType());
        config.setLateFeeValuePaise(request.getLateFeeValuePaise());
        config.setLateFeeEffectiveFrom(from);
        BillingConfig saved = billingConfigRepository.save(config);
        saved.setMessage(message);
        return saved;
    }

    private static boolean charges(BillingConfig c) {
        return c.getLateFeeValuePaise() != null && c.getLateFeeValuePaise() > 0;
    }

    static void validate(BillingConfig c) {
        if (c.getDefaultMaintenancePaise() == null || c.getDefaultMaintenancePaise() <= 0) {
            throw new BadRequestException("The default maintenance amount must be more than zero");
        }
        if (c.getDueDayOfMonth() == null || c.getDueDayOfMonth() < 1 || c.getDueDayOfMonth() > 28) {
            throw new BadRequestException("The due day must be from 1 to 28: days 29 to 31 do not exist in every month");
        }
        boolean percentage = "PERCENTAGE".equals(c.getLateFeeType());
        if (!percentage && !"FLAT".equals(c.getLateFeeType())) {
            throw new BadRequestException("The late fee type must be FLAT or PERCENTAGE");
        }
        if (c.getLateFeeValuePaise() == null) {
            return;
        }
        if (c.getLateFeeValuePaise() < 0) {
            throw new BadRequestException("The late fee cannot be negative");
        }
        if (percentage && c.getLateFeeValuePaise() > MAX_PERCENTAGE) {
            throw new BadRequestException("The late fee cannot be more than 100%");
        }
    }
}
