package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.entity.BillingConfig;
import com.apartmentledger.accounting.repository.BillingConfigRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;

@RestController
@RequestMapping("/api/admin/settings")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'AUDITOR')")
public class AdminSettingsController {

    private final BillingConfigRepository billingConfigRepository;

    @GetMapping("/billing")
    public ResponseEntity<BillingConfig> getBillingConfig(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        UUID societyId = principal.societyId();
        Optional<BillingConfig> config = billingConfigRepository.findBySocietyId(societyId);
        return config.map(ResponseEntity::ok)
                .orElseGet(() -> {
                    BillingConfig newConfig = new BillingConfig();
                    newConfig.setSocietyId(societyId);
                    return ResponseEntity.ok(newConfig);
                });
    }

    @PostMapping("/billing")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<BillingConfig> saveBillingConfig(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                            @RequestBody BillingConfig config) {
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
