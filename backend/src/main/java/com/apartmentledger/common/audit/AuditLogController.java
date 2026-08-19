package com.apartmentledger.common.audit;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/audit")
@RequiredArgsConstructor
public class AuditLogController {
    
    private final AuditLogRepository auditLogRepository;
    
    @GetMapping("/{societyId}")
    public ResponseEntity<List<AuditLog>> getAuditLogs(@PathVariable UUID societyId) {
        return ResponseEntity.ok(auditLogRepository.findBySocietyIdOrderByCreatedAtDesc(societyId));
    }
}
