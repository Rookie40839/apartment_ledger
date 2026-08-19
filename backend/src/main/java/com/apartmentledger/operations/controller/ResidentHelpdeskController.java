package com.apartmentledger.operations.controller;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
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
@RequestMapping("/api/resident/helpdesk")
@RequiredArgsConstructor
public class ResidentHelpdeskController {

    private final ComplaintService complaintService;

    @GetMapping("/complaints")
    public ResponseEntity<List<Complaint>> getMyComplaints(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(complaintService.getResidentComplaints(principal.userId()));
    }

    @GetMapping("/complaints/{id}/timeline")
    public ResponseEntity<List<ComplaintTimeline>> getTimeline(@PathVariable UUID id) {
        return ResponseEntity.ok(complaintService.getComplaintTimeline(id));
    }

    @PostMapping("/complaints")
    public ResponseEntity<Complaint> createComplaint(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                     @RequestBody Complaint complaint) {
        complaint.setSocietyId(principal.societyId());
        // In real app, aptCode and flatId are pulled from Resident entity which we can get via service or principal
        // Assume principal has flat info, or we look it up.
        // Hardcoded for MVP assuming resident is mapped properly in DB
        Complaint created = complaintService.createComplaint(complaint, principal.userId(), "APT-UNKNOWN", UUID.randomUUID());
        return ResponseEntity.ok(created);
    }

    @PostMapping("/complaints/{id}/comment")
    public ResponseEntity<Void> addComment(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                           @PathVariable UUID id,
                                           @RequestBody Map<String, String> request) {
        complaintService.addComment(id, request.get("comment"), principal.userId(), "RESIDENT");
        return ResponseEntity.ok().build();
    }
    
    @PostMapping("/complaints/{id}/reopen")
    public ResponseEntity<Complaint> reopenComplaint(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                     @PathVariable UUID id,
                                                     @RequestBody Map<String, String> request) {
        Complaint updated = complaintService.updateStatus(id, "REOPEN", request.get("note"), principal.userId(), "RESIDENT");
        return ResponseEntity.ok(updated);
    }
}
