package com.apartmentledger.operations.controller;

import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.paging.PageResponse;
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

import com.apartmentledger.operations.entity.ComplaintCategory;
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

    @GetMapping("/complaints/page")
    public PageResponse<Complaint> getComplaintPage(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                    @RequestParam(required = false) String status,
                                                    @RequestParam(required = false) UUID categoryId,
                                                    @RequestParam(required = false) String q,
                                                    @RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "50") int size) {
        return complaintService.findSocietyComplaints(principal.societyId(), status, categoryId, q, page, size);
    }

    @GetMapping("/complaints/{id}")
    public Complaint getComplaint(@AuthenticationPrincipal ApartmentLedgerPrincipal principal, @PathVariable UUID id) {
        return complaintService.getSocietyComplaint(principal.societyId(), id);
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

    // ---- HD-002: complaint categories ----

    public record CategoryRequest(String name) {}

    @GetMapping("/categories")
    public ResponseEntity<List<ComplaintCategory>> categories(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(complaintService.getAllCategories(principal.societyId()));
    }

    @PostMapping("/categories")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<ComplaintCategory> createCategory(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                            @RequestBody CategoryRequest request) {
        return ResponseEntity.ok(complaintService.createCategory(principal.societyId(), request.name()));
    }

    @PutMapping("/categories/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<ComplaintCategory> renameCategory(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                            @PathVariable UUID id, @RequestBody CategoryRequest request) {
        return ResponseEntity.ok(complaintService.renameCategory(principal.societyId(), id, request.name()));
    }

    @PostMapping("/categories/{id}/deactivate")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<ComplaintCategory> deactivateCategory(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                                @PathVariable UUID id) {
        return ResponseEntity.ok(complaintService.setCategoryActive(principal.societyId(), id, false));
    }

    @PostMapping("/categories/{id}/activate")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<ComplaintCategory> activateCategory(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                              @PathVariable UUID id) {
        return ResponseEntity.ok(complaintService.setCategoryActive(principal.societyId(), id, true));
    }

    @DeleteMapping("/categories/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Void> deleteCategory(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                               @PathVariable UUID id) {
        complaintService.deleteCategory(principal.societyId(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/assignees")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<List<Map<String, String>>> getAssignees(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        List<Map<String, String>> staff = complaintService.getAssignableStaff(principal.societyId()).stream()
                .map((Admin a) -> Map.of("id", a.getId().toString(), "fullName", a.getFullName(), "role", a.getRole()))
                .toList();
        return ResponseEntity.ok(staff);
    }

    @PostMapping("/complaints/{id}/assign")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Complaint> assignComplaint(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                     @PathVariable UUID id,
                                                     @RequestBody Map<String, String> request) {
        String raw = request.get("adminId");
        UUID assigneeId;
        try {
            assigneeId = (raw == null || raw.isBlank()) ? null : UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("adminId is not a valid id");
        }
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
