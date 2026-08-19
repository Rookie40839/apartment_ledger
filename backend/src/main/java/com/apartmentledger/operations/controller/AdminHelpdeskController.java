package com.apartmentledger.operations.controller;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.operations.dto.HelpdeskAnalyticsResponse;
import com.apartmentledger.operations.entity.Complaint;
import com.apartmentledger.operations.entity.ComplaintTimeline;
import com.apartmentledger.operations.service.ComplaintService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/helpdesk")
@RequiredArgsConstructor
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
    public ResponseEntity<List<ComplaintTimeline>> getTimeline(@PathVariable UUID id) {
        return ResponseEntity.ok(complaintService.getComplaintTimeline(id));
    }

    @PostMapping("/complaints/{id}/status")
    public ResponseEntity<Complaint> updateStatus(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                  @PathVariable UUID id,
                                                  @RequestBody Map<String, String> request) {
        Complaint updated = complaintService.updateStatus(id, request.get("status"), request.get("note"), principal.userId(), "ADMIN");
        return ResponseEntity.ok(updated);
    }

    @PostMapping("/complaints/{id}/assign")
    public ResponseEntity<Complaint> assignComplaint(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                     @PathVariable UUID id,
                                                     @RequestBody Map<String, String> request) {
        UUID assigneeId = UUID.fromString(request.get("adminId"));
        Complaint updated = complaintService.assignComplaint(id, assigneeId, principal.userId());
        return ResponseEntity.ok(updated);
    }

    @PostMapping("/complaints/{id}/comment")
    public ResponseEntity<Void> addComment(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                           @PathVariable UUID id,
                                           @RequestBody Map<String, String> request) {
        complaintService.addComment(id, request.get("comment"), principal.userId(), "ADMIN");
        return ResponseEntity.ok().build();
    }
}
