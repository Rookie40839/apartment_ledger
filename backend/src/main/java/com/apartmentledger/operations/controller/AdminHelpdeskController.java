package com.apartmentledger.operations.controller;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.operations.dto.HelpdeskAnalyticsResponse;
import com.apartmentledger.operations.entity.Complaint;
import com.apartmentledger.operations.entity.ComplaintTimeline;
import com.apartmentledger.operations.service.ComplaintService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping(value = "/api/v1/admin/helpdesk", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'AUDITOR')")
public class AdminHelpdeskController {

    private final ComplaintService complaintService;

    @GetMapping("/complaints")
    public ResponseEntity<List<Complaint>> getComplaints(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(complaintService.getSocietyComplaints(principal.societyId()));
    }

    @GetMapping("/analytics")
    public ResponseEntity<HelpdeskAnalyticsResponse> getAnalytics(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(complaintService.getAnalytics(principal.societyId()));
    }

    @GetMapping("/complaints/{id}/timeline")
    public ResponseEntity<List<ComplaintTimeline>> getTimeline(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                                @PathVariable UUID id) {
        return ResponseEntity.ok(complaintService.getComplaintTimeline(principal.societyId(), id));
    }

    @GetMapping("/complaints/{id}/attachments")
    public ResponseEntity<List<Map<String, Object>>> getAttachments(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                                    @PathVariable UUID id) {
        return ResponseEntity.ok(complaintService.getAttachmentsForAdmin(principal.societyId(), id));
    }

    @PostMapping("/complaints/{id}/status")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Complaint> updateStatus(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                  @PathVariable UUID id,
                                                  @RequestBody Map<String, String> request) {
        Complaint updated = complaintService.updateStatus(principal.societyId(), id, request.get("status"), request.get("note"), principal.userId(), "ADMIN");
        return ResponseEntity.ok(updated);
    }

    @PostMapping("/complaints/{id}/assign")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Complaint> assignComplaint(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                     @PathVariable UUID id,
                                                     @RequestBody Map<String, String> request) {
        UUID assigneeId = UUID.fromString(request.get("adminId"));
        Complaint updated = complaintService.assignComplaint(principal.societyId(), id, assigneeId, principal.userId());
        return ResponseEntity.ok(updated);
    }

    @PostMapping("/complaints/{id}/comment")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Void> addComment(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                           @PathVariable UUID id,
                                           @RequestBody Map<String, String> request) {
        complaintService.addComment(principal.societyId(), id, request.get("comment"), principal.userId(), "ADMIN");
        return ResponseEntity.ok().build();
    }
}
