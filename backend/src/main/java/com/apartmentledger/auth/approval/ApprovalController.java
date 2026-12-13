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

/** FT5: a society's ADMIN/SUPER_ADMIN approves or rejects its own pending residents and admins. */
@RestController
@RequestMapping(value = "/api/v1/admin/approvals", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
public class ApprovalController {

    private final ApprovalService approvalService;

    public record RejectRequest(String reason) {}

    @GetMapping
    public ResponseEntity<List<ApprovalService.PendingRegistration>> pending(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(approvalService.pending(principal.societyId()));
    }

    @PostMapping("/{type}/{id}/approve")
    public ResponseEntity<ApprovalService.Decision> approve(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                            @PathVariable String type, @PathVariable UUID id) {
        return ResponseEntity.ok(approvalService.approve(principal.societyId(), type, id, principal.userId()));
    }

    @PostMapping("/{type}/{id}/reject")
    public ResponseEntity<ApprovalService.Decision> reject(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                           @PathVariable String type, @PathVariable UUID id,
                                                           @RequestBody(required = false) RejectRequest request) {
        return ResponseEntity.ok(approvalService.reject(principal.societyId(), type, id, principal.userId(),
                request == null ? null : request.reason()));
    }
}
