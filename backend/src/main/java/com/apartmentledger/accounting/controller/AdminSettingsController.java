package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.entity.BillingConfig;
import com.apartmentledger.accounting.repository.BillingConfigRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;

@RestController
@RequestMapping("/api/admin/settings")
@RequiredArgsConstructor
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
    public ResponseEntity<BillingConfig> saveBillingConfig(@RequestBody BillingConfig config) {
        Optional<BillingConfig> existing = billingConfigRepository.findBySocietyId(config.getSocietyId());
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
