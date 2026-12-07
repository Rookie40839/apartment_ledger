package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.entity.BillingConfig;
import com.apartmentledger.accounting.repository.BillingConfigRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.config.security.SecurityUtils;

@RestController
@RequestMapping(value = "/api/v1/admin/settings", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'AUDITOR')")
public class AdminSettingsController {

    private final BillingConfigRepository billingConfigRepository;

    @GetMapping(value = {"/billing", "/billing/{societyId}"})
    public ResponseEntity<BillingConfig> getBillingConfig(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @PathVariable(required = false) UUID societyId) {
        SecurityUtils.validateSocietyAccess(principal, societyId);
        UUID targetSocietyId = principal.societyId();
        Optional<BillingConfig> config = billingConfigRepository.findBySocietyId(targetSocietyId);
        return config.map(ResponseEntity::ok)
                .orElseGet(() -> {
                    BillingConfig newConfig = new BillingConfig();
                    newConfig.setSocietyId(targetSocietyId);
                    return ResponseEntity.ok(newConfig);
                });
    }

    @PostMapping(value = {"/billing", "/billing/{societyId}"})
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<BillingConfig> saveBillingConfig(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                            @PathVariable(required = false) UUID societyId,
                                                            @RequestBody BillingConfig config) {
        if (societyId != null) {
            SecurityUtils.validateSocietyAccess(principal, societyId);
        }
        SecurityUtils.validateSocietyAccess(principal, config.getSocietyId());
        // NEVER trust config.getSocietyId() from the client — a caller could otherwise
        // overwrite another society's late fee / due date configuration.
        config.setSocietyId(principal.societyId());
        Optional<BillingConfig> existing = billingConfigRepository.findBySocietyId(principal.societyId());
        if (existing.isPresent()) {
            BillingConfig c = existing.get();
            c.setDefaultMaintenancePaise(config.getDefaultMaintenancePaise());
            c.setDueDayOfMonth(config.getDueDayOfMonth());
            c.setLateFeeType(config.getLateFeeType());
            c.setLateFeeValuePaise(config.getLateFeeValuePaise());
            c.setLateFeeEffectiveFrom(config.getLateFeeEffectiveFrom());
            return ResponseEntity.ok(billingConfigRepository.save(c));
        }
        return ResponseEntity.ok(billingConfigRepository.save(config));
    }
}
