package com.apartmentledger.auth.approval;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * FT5: platform admins (from PLATFORM_ADMIN_EMAILS) approve or reject new societies. The service
 * methods run in system scope because a pending society is not the caller's own.
 */
@RestController
@RequestMapping(value = "/api/v1/platform/societies", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
public class PlatformApprovalController {

    private final ApprovalService approvalService;

    @GetMapping("/pending")
    public ResponseEntity<List<ApprovalService.PendingSociety>> pending() {
        return ResponseEntity.ok(approvalService.pendingSocieties());
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<ApprovalService.Decision> approve(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                            @PathVariable UUID id) {
        return ResponseEntity.ok(approvalService.approveSociety(id, principal.userId()));
    }

    @PostMapping("/{id}/reject")
    public ResponseEntity<ApprovalService.Decision> reject(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                           @PathVariable UUID id,
                                                           @RequestBody(required = false) ApprovalController.RejectRequest request) {
        return ResponseEntity.ok(approvalService.rejectSociety(id, principal.userId(),
                request == null ? null : request.reason()));
    }
}
