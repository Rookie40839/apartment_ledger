package com.apartmentledger.operations.service;

import com.apartmentledger.common.audit.Auditable;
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

    public List<ComplaintTimeline> getComplaintTimeline(UUID complaintId) {
        return timelineRepository.findByComplaintIdOrderByCreatedAtAsc(complaintId);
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

    @Auditable(module = "HELPDESK", action = "UPDATE_COMPLAINT_STATUS")
    @Transactional
    public Complaint updateStatus(UUID complaintId, String newStatus, String note, UUID actorId, String actorType) {
        Complaint complaint = complaintRepository.findById(complaintId)
                .orElseThrow(() -> new IllegalArgumentException("Complaint not found"));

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

    @Auditable(module = "HELPDESK", action = "ASSIGN_COMPLAINT")
    @Transactional
    public Complaint assignComplaint(UUID complaintId, UUID adminId, UUID assigningAdminId) {
        Complaint complaint = complaintRepository.findById(complaintId)
                .orElseThrow(() -> new IllegalArgumentException("Complaint not found"));

        complaint.setAssignedTo(adminId);
        complaint = complaintRepository.save(complaint);
        
        addTimelineEntry(complaintId, assigningAdminId, "ADMIN", "ASSIGNMENT", null, null, "Assigned to admin: " + adminId);
        
        return complaint;
    }

    @Auditable(module = "HELPDESK", action = "ADD_COMMENT")
    @Transactional
    public void addComment(UUID complaintId, String comment, UUID actorId, String actorType) {
        addTimelineEntry(complaintId, actorId, actorType, "COMMENT", null, null, comment);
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
