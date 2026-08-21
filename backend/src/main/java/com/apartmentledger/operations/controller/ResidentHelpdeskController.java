package com.apartmentledger.operations.controller;

import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.ResidentRepository;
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
    private final ResidentRepository residentRepository;

    @GetMapping("/complaints")
    public ResponseEntity<List<Complaint>> getMyComplaints(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(complaintService.getResidentComplaints(principal.userId()));
    }

    @GetMapping("/complaints/{id}/timeline")
    public ResponseEntity<List<ComplaintTimeline>> getTimeline(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                                @PathVariable UUID id) {
        // Verifies this resident actually owns the complaint — previously any
        // authenticated resident could read any complaint's timeline by ID.
        return ResponseEntity.ok(complaintService.getComplaintTimelineForResident(principal.userId(), id));
    }

    @PostMapping("/complaints")
    public ResponseEntity<Complaint> createComplaint(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                     @RequestBody Complaint complaint) {
        // Pull the resident's real flat/apt from the DB instead of trusting the
        // client body — previously this was hardcoded to a random flatId, which
        // meant every complaint was silently associated with a non-existent flat.
        Resident resident = residentRepository.findById(principal.userId())
                .orElseThrow(() -> new IllegalStateException("Resident not found"));
        complaint.setSocietyId(principal.societyId());
        Complaint created = complaintService.createComplaint(complaint, principal.userId(), resident.getAptCode(), resident.getFlatId());
        return ResponseEntity.ok(created);
    }

    @PostMapping("/complaints/{id}/comment")
    public ResponseEntity<Void> addComment(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                           @PathVariable UUID id,
                                           @RequestBody Map<String, String> request) {
        // Verifies ownership — previously any resident could comment on any complaint by ID.
        complaintService.addCommentAsResident(principal.userId(), id, request.get("comment"));
        return ResponseEntity.ok().build();
    }
    
    @PostMapping("/complaints/{id}/reopen")
    public ResponseEntity<Complaint> reopenComplaint(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                     @PathVariable UUID id,
                                                     @RequestBody Map<String, String> request) {
        // Verifies ownership and enforces the 7-day reopen window (HD-009) — previously
        // any resident could reopen any complaint, with no ownership or time check at all.
        Complaint updated = complaintService.reopenComplaintAsResident(principal.userId(), id, request.get("note"));
        return ResponseEntity.ok(updated);
    }
}
