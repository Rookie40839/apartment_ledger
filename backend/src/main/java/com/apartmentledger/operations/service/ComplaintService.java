package com.apartmentledger.operations.service;

import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.operations.dto.HelpdeskAnalyticsResponse;
import com.apartmentledger.operations.entity.Complaint;
import com.apartmentledger.operations.entity.ComplaintTimeline;
import com.apartmentledger.operations.repository.ComplaintRepository;
import com.apartmentledger.operations.repository.ComplaintTimelineRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ComplaintService {

    private final ComplaintRepository complaintRepository;
    private final ComplaintTimelineRepository timelineRepository;
    private final NotificationService notificationService;

    public List<Complaint> getResidentComplaints(UUID residentId) {
        return complaintRepository.findByResidentIdOrderByCreatedAtDesc(residentId);
    }

    public List<Complaint> getSocietyComplaints(UUID societyId) {
        return complaintRepository.findBySocietyIdOrderByCreatedAtDesc(societyId);
    }

    // Admin-facing: caller must belong to the same society as the complaint.
    public List<ComplaintTimeline> getComplaintTimeline(UUID societyId, UUID complaintId) {
        Complaint complaint = getComplaintOwnedBySociety(societyId, complaintId);
        return timelineRepository.findByComplaintIdOrderByCreatedAtAsc(complaint.getId());
    }

    // Resident-facing: caller must be the resident who filed the complaint.
    public List<ComplaintTimeline> getComplaintTimelineForResident(UUID residentId, UUID complaintId) {
        Complaint complaint = getComplaintOwnedByResident(residentId, complaintId);
        return timelineRepository.findByComplaintIdOrderByCreatedAtAsc(complaint.getId());
    }

    private Complaint getComplaintOwnedBySociety(UUID societyId, UUID complaintId) {
        Complaint complaint = complaintRepository.findById(complaintId)
                .orElseThrow(() -> new ResourceNotFoundException("Complaint not found"));
        if (!complaint.getSocietyId().equals(societyId)) {
            throw new BadRequestException("Complaint does not belong to this society");
        }
        return complaint;
    }

    private Complaint getComplaintOwnedByResident(UUID residentId, UUID complaintId) {
        Complaint complaint = complaintRepository.findById(complaintId)
                .orElseThrow(() -> new ResourceNotFoundException("Complaint not found"));
        if (!complaint.getResidentId().equals(residentId)) {
            throw new BadRequestException("Complaint does not belong to this resident");
        }
        return complaint;
    }

    @Auditable(module = "HELPDESK", action = "CREATE_COMPLAINT")
    @Transactional
    public Complaint createComplaint(Complaint complaint, UUID residentId, String aptCode, UUID flatId) {
        complaint.setResidentId(residentId);
        complaint.setAptCode(aptCode);
        complaint.setFlatId(flatId);
        complaint.setStatus("OPEN");
        
        // Generate ticket ID (Simple approach: TKT-UUID_prefix)
        complaint.setTicketId("TKT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        
        Complaint saved = complaintRepository.save(complaint);
        
        addTimelineEntry(saved.getId(), residentId, "RESIDENT", "STATUS_CHANGE", null, "OPEN", "Complaint logged");
        
        return saved;
    }

    // Used by admins: societyId is derived from the admin's JWT, never from the client.
    @Auditable(module = "HELPDESK", action = "UPDATE_COMPLAINT_STATUS")
    @Transactional
    public Complaint updateStatus(UUID societyId, UUID complaintId, String newStatus, String note, UUID actorId, String actorType) {
        Complaint complaint = getComplaintOwnedBySociety(societyId, complaintId);

        if ("CLOSED".equals(complaint.getStatus()) && !"REOPEN".equals(newStatus)) {
            throw new IllegalStateException("Cannot update a closed complaint");
        }

        String oldStatus = complaint.getStatus();
        
        if ("REOPEN".equals(newStatus)) {
            newStatus = "OPEN";
            complaint.setResolvedAt(null);
            complaint.setClosedAt(null);
        } else if ("RESOLVED".equals(newStatus)) {
            complaint.setResolvedAt(OffsetDateTime.now());
            complaint.setResolutionNotes(note);
        } else if ("CLOSED".equals(newStatus)) {
            complaint.setClosedAt(OffsetDateTime.now());
        }

        complaint.setStatus(newStatus);
        complaint = complaintRepository.save(complaint);
        
        addTimelineEntry(complaintId, actorId, actorType, "STATUS_CHANGE", oldStatus, newStatus, note);
        
        // Notify Resident if Admin updated
        if ("ADMIN".equals(actorType)) {
            notificationService.sendNotification(
                    complaint.getSocietyId(),
                    complaint.getResidentId(),
                    "RESIDENT",
                    "COMPLAINT_UPDATED",
                    "Complaint " + complaint.getTicketId() + " Status Updated",
                    "Status changed from " + oldStatus + " to " + newStatus,
                    "/resident/helpdesk/" + complaintId,
                    null
            );
        }
        
        return complaint;
    }

    // Resident-facing reopen: verifies the resident owns the complaint (not just its status),
    // and enforces the SRS's 7-day reopen window (HD-009).
    @Auditable(module = "HELPDESK", action = "UPDATE_COMPLAINT_STATUS")
    @Transactional
    public Complaint reopenComplaintAsResident(UUID residentId, UUID complaintId, String note) {
        Complaint complaint = getComplaintOwnedByResident(residentId, complaintId);

        if (!"RESOLVED".equals(complaint.getStatus()) && !"CLOSED".equals(complaint.getStatus())) {
            throw new BadRequestException("Only resolved or closed complaints can be reopened");
        }
        OffsetDateTime resolvedAt = complaint.getResolvedAt();
        if (resolvedAt == null || resolvedAt.isBefore(OffsetDateTime.now().minusDays(7))) {
            throw new BadRequestException("Complaint can only be reopened within 7 days of resolution");
        }

        return updateStatus(complaint.getSocietyId(), complaintId, "REOPEN", note, residentId, "RESIDENT");
    }

    @Auditable(module = "HELPDESK", action = "ASSIGN_COMPLAINT")
    @Transactional
    public Complaint assignComplaint(UUID societyId, UUID complaintId, UUID adminId, UUID assigningAdminId) {
        Complaint complaint = getComplaintOwnedBySociety(societyId, complaintId);

        complaint.setAssignedTo(adminId);
        complaint = complaintRepository.save(complaint);
        
        addTimelineEntry(complaintId, assigningAdminId, "ADMIN", "ASSIGNMENT", null, null, "Assigned to admin: " + adminId);
        
        return complaint;
    }

    // Admin-facing comment: verifies the complaint belongs to the admin's society.
    @Auditable(module = "HELPDESK", action = "ADD_COMMENT")
    @Transactional
    public void addComment(UUID societyId, UUID complaintId, String comment, UUID actorId, String actorType) {
        getComplaintOwnedBySociety(societyId, complaintId);
        addTimelineEntry(complaintId, actorId, actorType, "COMMENT", null, null, comment);
    }

    // Resident-facing comment: verifies the resident owns the complaint.
    @Auditable(module = "HELPDESK", action = "ADD_COMMENT")
    @Transactional
    public void addCommentAsResident(UUID residentId, UUID complaintId, String comment) {
        getComplaintOwnedByResident(residentId, complaintId);
        addTimelineEntry(complaintId, residentId, "RESIDENT", "COMMENT", null, null, comment);
    }

    private void addTimelineEntry(UUID complaintId, UUID actorId, String actorType, String action, String oldStatus, String newStatus, String note) {
        ComplaintTimeline timeline = ComplaintTimeline.builder()
                .complaintId(complaintId)
                .actorId(actorId)
                .actorType(actorType)
                .action(action)
                .oldStatus(oldStatus)
                .newStatus(newStatus)
                .note(note)
                .build();
        timelineRepository.save(timeline);
    }

    public HelpdeskAnalyticsResponse getAnalytics(UUID societyId) {
        List<Complaint> allComplaints = complaintRepository.findBySocietyIdOrderByCreatedAtDesc(societyId);
        
        long total = allComplaints.size();
        long open = allComplaints.stream().filter(c -> "OPEN".equals(c.getStatus())).count();
        long resolved = allComplaints.stream().filter(c -> "RESOLVED".equals(c.getStatus())).count();
        long closed = allComplaints.stream().filter(c -> "CLOSED".equals(c.getStatus())).count();
        
        Map<UUID, Long> openByCategory = allComplaints.stream()
            .filter(c -> "OPEN".equals(c.getStatus()))
            .collect(Collectors.groupingBy(Complaint::getCategoryId, Collectors.counting()));
            
        // Calculate average resolution time (hours)
        List<Complaint> resolvedOrClosed = allComplaints.stream()
            .filter(c -> c.getResolvedAt() != null)
            .collect(Collectors.toList());
            
        double avgTime = 0.0;
        if (!resolvedOrClosed.isEmpty()) {
            long totalHours = 0;
            for (Complaint c : resolvedOrClosed) {
                totalHours += Duration.between(c.getCreatedAt(), c.getResolvedAt()).toHours();
            }
            avgTime = (double) totalHours / resolvedOrClosed.size();
        }
        
        HelpdeskAnalyticsResponse response = new HelpdeskAnalyticsResponse();
        response.setSocietyId(societyId);
        response.setTotalComplaints(total);
        response.setOpenComplaints(open);
        response.setResolvedComplaints(resolved);
        response.setClosedComplaints(closed);
        response.setOpenComplaintsByCategory(openByCategory);
        response.setAverageResolutionTimeHours(avgTime);
        
        return response;
    }
}
