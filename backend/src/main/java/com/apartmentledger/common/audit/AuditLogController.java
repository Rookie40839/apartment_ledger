package com.apartmentledger.common.audit;

import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.config.security.SecurityUtils;

// Auditor is explicitly included here — per the SRS, Auditor has read-only
// access to audit logs and all financial records.
@RestController
@RequestMapping(value = "/api/v1/admin/audit", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'AUDITOR')")
public class AuditLogController {
    
    private final AuditLogRepository auditLogRepository;
    
    @GetMapping(value = {"", "/{societyId}"})
    public ResponseEntity<List<AuditLog>> getAuditLogs(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @PathVariable(required = false) UUID societyId) {
        SecurityUtils.validateSocietyAccess(principal, societyId);
        return ResponseEntity.ok(auditLogRepository.findBySocietyIdOrderByCreatedAtDesc(principal.societyId()));
    }
}
