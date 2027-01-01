package com.apartmentledger.operations.service;

import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.common.paging.PageResponse;
import com.apartmentledger.common.paging.Paging;
import com.apartmentledger.operations.dto.CreateComplaintRequest;
import com.apartmentledger.operations.dto.HelpdeskAnalyticsResponse;
import com.apartmentledger.operations.entity.Complaint;
import com.apartmentledger.operations.entity.ComplaintCategory;
import com.apartmentledger.operations.entity.ComplaintTimeline;
import com.apartmentledger.operations.entity.HelpdeskAttachment;
import com.apartmentledger.operations.repository.ComplaintCategoryRepository;
import com.apartmentledger.operations.repository.ComplaintRepository;
import com.apartmentledger.operations.repository.ComplaintTimelineRepository;
import com.apartmentledger.operations.repository.HelpdeskAttachmentRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ComplaintService {

    private final ComplaintRepository complaintRepository;
    private final ComplaintCategoryRepository categoryRepository;
    private final ComplaintTimelineRepository timelineRepository;
    private final HelpdeskAttachmentRepository attachmentRepository;
    private final S3StorageService s3StorageService;
    private final NotificationService notificationService;
    private final AdminRepository adminRepository;
    private final com.apartmentledger.auth.repository.ResidentRepository residentRepository;
    private final SocietyRepository societyRepository;

    /** Roles that can work a complaint, and therefore be assigned one. */
    static final List<String> ASSIGNABLE_ROLES = List.of("ADMIN", "SUPER_ADMIN");

    /** What residents can file under: active categories only. */
    public List<ComplaintCategory> getCategories(UUID societyId) {
        return categoryRepository.findBySocietyIdAndActiveTrue(societyId);
    }

    // ---- HD-002: category management (admins) ----

    public List<ComplaintCategory> getAllCategories(UUID societyId) {
        return categoryRepository.findBySocietyId(societyId);
    }

    @Auditable(module = "HELPDESK", action = "CREATE_CATEGORY")
    @Transactional
    public ComplaintCategory createCategory(UUID societyId, String name) {
        String clean = categoryName(name);
        requireUniqueName(societyId, clean, null);
        return categoryRepository.save(ComplaintCategory.builder().societyId(societyId).name(clean).isDefault(false).build());
    }

    @Auditable(module = "HELPDESK", action = "RENAME_CATEGORY")
    @Transactional
    public ComplaintCategory renameCategory(UUID societyId, UUID categoryId, String name) {
        ComplaintCategory category = categoryOfSociety(societyId, categoryId);
        String clean = categoryName(name);
        requireUniqueName(societyId, clean, categoryId);
        category.setName(clean);
        return categoryRepository.save(category);
    }

    @Auditable(module = "HELPDESK", action = "SET_CATEGORY_ACTIVE")
    @Transactional
    public ComplaintCategory setCategoryActive(UUID societyId, UUID categoryId, boolean active) {
        ComplaintCategory category = categoryOfSociety(societyId, categoryId);
        category.setActive(active);
        return categoryRepository.save(category);
    }

    /** Only a category no complaint has used can be deleted; otherwise deactivate it. */
    @Auditable(module = "HELPDESK", action = "DELETE_CATEGORY")
    @Transactional
    public void deleteCategory(UUID societyId, UUID categoryId) {
        ComplaintCategory category = categoryOfSociety(societyId, categoryId);
        if (complaintRepository.existsByCategoryId(categoryId)) {
            throw new com.apartmentledger.common.exception.ConflictException(
                    "Complaints use this category, so it cannot be deleted. Deactivate it instead.");
        }
        categoryRepository.delete(category);
    }

    private ComplaintCategory categoryOfSociety(UUID societyId, UUID categoryId) {
        return categoryRepository.findByIdAndSocietyId(categoryId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Complaint category not found"));
    }

    private static String categoryName(String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty() || clean.length() > 100) {
            throw new BadRequestException("A category name must be 1 to 100 characters");
        }
        return clean;
    }

    private void requireUniqueName(UUID societyId, String name, UUID exceptId) {
        boolean taken = categoryRepository.findBySocietyId(societyId).stream()
                .anyMatch(c -> !c.getId().equals(exceptId) && c.getName().equalsIgnoreCase(name));
        if (taken) {
            throw new com.apartmentledger.common.exception.ConflictException("A category with this name already exists");
        }
    }

    public Map<String, String> getAttachmentUploadUrl(UUID societyId, String fileName, String contentType, long sizeBytes) {
        if (contentType == null || !DocumentService.ALLOWED_CONTENT_TYPES.contains(contentType.toLowerCase())) {
            throw new BadRequestException("Unsupported content type: " + contentType);
        }
        if (sizeBytes <= 0 || sizeBytes > DocumentService.MAX_FILE_SIZE_BYTES) {
            throw new BadRequestException("File size must be between 1 byte and 5 MB");
        }
        String base = (fileName == null) ? "" : fileName.replace("\\", "/");
        int lastSlash = base.lastIndexOf('/');
        if (lastSlash >= 0) base = base.substring(lastSlash + 1);
        String sanitized = base.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (sanitized.isBlank() || sanitized.equals(".") || sanitized.equals("..")) sanitized = "file";

        String key = "societies/" + societyId + "/helpdesk/" + UUID.randomUUID() + "/" + sanitized;
        String url = s3StorageService.generateUploadPresignedUrl(key, contentType);
        return Map.of("url", url, "s3Key", key);
    }

    public List<Map<String, Object>> getAttachmentsForResident(UUID societyId, UUID residentId, UUID complaintId) {
        Complaint complaint = complaintRepository.findById(complaintId)
                .orElseThrow(() -> new ResourceNotFoundException("Complaint not found"));
        if (!complaint.getSocietyId().equals(societyId) || !complaint.getResidentId().equals(residentId)) {
            throw new ForbiddenException("Access denied to complaint attachments");
        }
        return toAttachmentResponses(complaintId);
    }

    public List<Map<String, Object>> getAttachmentsForAdmin(UUID societyId, UUID complaintId) {
        Complaint complaint = complaintRepository.findById(complaintId)
                .orElseThrow(() -> new ResourceNotFoundException("Complaint not found"));
        if (!complaint.getSocietyId().equals(societyId)) {
            throw new ForbiddenException("Access denied to complaint attachments");
        }
        return toAttachmentResponses(complaintId);
    }

    private List<Map<String, Object>> toAttachmentResponses(UUID complaintId) {
        return attachmentRepository.findByComplaintId(complaintId).stream()
                .map(att -> Map.<String, Object>of(
                        "id", att.getId(),
                        "fileName", att.getFileName(),
                        "s3Key", att.getS3Key(),
                        "url", s3StorageService.generateDownloadPresignedUrl(att.getS3Key())
                ))
                .toList();
    }

    public List<Complaint> getResidentComplaints(UUID residentId) {
        return complaintRepository.findByResidentIdOrderByCreatedAtDesc(residentId);
    }

    /** Every complaint at once, for app versions from before {@link #findSocietyComplaints}. */
    public List<Complaint> getSocietyComplaints(UUID societyId) {
        Paging.requireUnpagedSize(complaintRepository.countBySocietyId(societyId));
        return complaintRepository.findBySocietyIdOrderByCreatedAtDesc(societyId);
    }

    /** A page of them, newest first. {@code status} ACTIVE means open or in progress; {@code search} matches part of the apartment code. */
    public PageResponse<Complaint> findSocietyComplaints(UUID societyId, String status, UUID categoryId, String search,
                                                         int page, int size) {
        Specification<Complaint> where = (complaint, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            all.add(cb.equal(complaint.get("societyId"), societyId));
            if ("ACTIVE".equals(status)) {
                all.add(complaint.get("status").in("OPEN", "IN_PROGRESS"));
            } else if (Paging.given(status)) {
                all.add(cb.equal(complaint.get("status"), status));
            }
            if (categoryId != null) all.add(cb.equal(complaint.get("categoryId"), categoryId));
            if (Paging.given(search)) all.add(Paging.contains(cb, complaint.get("aptCode"), search));
            return cb.and(all.toArray(new Predicate[0]));
        };
        return PageResponse.of(Paging.find(complaintRepository, where, page, size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"))));
    }

    public Complaint getSocietyComplaint(UUID societyId, UUID complaintId) {
        return getComplaintOwnedBySociety(societyId, complaintId);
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
    public Complaint createComplaint(UUID societyId, CreateComplaintRequest request, UUID residentId, String aptCode, UUID flatId) {
        ComplaintCategory category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Complaint category not found"));
        if (!category.getSocietyId().equals(societyId)) {
            throw new ForbiddenException("Complaint category does not belong to your society");
        }
        if (!category.isActive()) {
            throw new BadRequestException("This category is no longer in use. Choose another one.");
        }

        List<String> keys = request.attachmentKeys() != null ? request.attachmentKeys() : List.of();
        if (keys.size() > 3) {
            throw new BadRequestException("At most 3 attachments are allowed");
        }
        String expectedPrefix = "societies/" + societyId + "/helpdesk/";
        for (String key : keys) {
            if (key == null || !key.startsWith(expectedPrefix) || key.contains("..")) {
                throw new BadRequestException("Invalid attachment key: must be server-generated for this society");
            }
        }

        Complaint complaint = new Complaint();
        complaint.setSocietyId(societyId);
        complaint.setCategoryId(request.categoryId());
        complaint.setTitle(request.title());
        complaint.setDescription(request.description());
        complaint.setResidentId(residentId);
        complaint.setAptCode(aptCode);
        complaint.setFlatId(flatId);
        complaint.setStatus("OPEN");
        complaint.setTicketId(nextTicketId(societyId));

        Complaint saved = complaintRepository.save(complaint);

        for (String key : keys) {
            String fileName = key.substring(key.lastIndexOf('/') + 1);
            attachmentRepository.save(HelpdeskAttachment.builder()
                    .complaintId(saved.getId())
                    .societyId(societyId)
                    .s3Key(key)
                    .fileName(fileName)
                    .uploadedBy(residentId)
                    .build());
        }

        addTimelineEntry(saved.getId(), residentId, "RESIDENT", "STATUS_CHANGE", null, "OPEN", "Complaint logged");
        notifyAllAdmins(saved, "COMPLAINT_CREATED",
                "New complaint " + saved.getTicketId() + " from " + aptCode, saved.getTitle());
        return saved;
    }

    /**
     * TKT-<IST year>-<seq>, the sequence per society and never reset (HD-003). The society row is
     * locked for the rest of this transaction, so two complaints filed at once get consecutive numbers.
     */
    private String nextTicketId(UUID societyId) {
        Society society = societyRepository.findByIdForUpdate(societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Society not found"));
        int seq = society.getLastTicketSeq() + 1;
        society.setLastTicketSeq(seq);
        societyRepository.save(society);
        return String.format("TKT-%d-%04d", AppTime.today().getYear(), seq);
    }

    /**
     * The moves an admin may make (HD-005). The values are exactly the complaints_status_check values (V8).
     * OPEN -> IN_PROGRESS -> RESOLVED -> CLOSED, RESOLVED -> OPEN (reopen), IN_PROGRESS -> OPEN, and
     * OPEN -> CLOSED only with a note. A CLOSED complaint is reopened only by its resident, through
     * reopenComplaintAsResident and its 7-day window.
     */
    static final Map<String, Set<String>> ALLOWED_TRANSITIONS = Map.of(
            "OPEN", Set.of("IN_PROGRESS", "CLOSED"),
            "IN_PROGRESS", Set.of("RESOLVED", "OPEN"),
            "RESOLVED", Set.of("CLOSED", "OPEN"),
            "CLOSED", Set.of());

    // Used by admins: societyId is derived from the admin's JWT, never from the client.
    @Auditable(module = "HELPDESK", action = "UPDATE_COMPLAINT_STATUS")
    @Transactional
    public Complaint updateStatus(UUID societyId, UUID complaintId, String newStatus, String note, UUID actorId, String actorType) {
        Complaint complaint = getComplaintOwnedBySociety(societyId, complaintId);
        String oldStatus = complaint.getStatus();
        Set<String> allowed = ALLOWED_TRANSITIONS.getOrDefault(oldStatus, Set.of());
        if (newStatus == null || !allowed.contains(newStatus)) {
            throw new BadRequestException("Cannot move a complaint from " + oldStatus + " to " + newStatus
                    + (allowed.isEmpty() ? ". A closed complaint can only be reopened by its resident."
                            : ". Allowed: " + allowed.stream().sorted().collect(Collectors.joining(", "))));
        }
        if ("OPEN".equals(oldStatus) && "CLOSED".equals(newStatus) && (note == null || note.isBlank())) {
            throw new BadRequestException("Say why you are closing a complaint that was never worked on");
        }
        return applyStatusChange(complaint, newStatus, note, actorId, actorType);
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

        return applyStatusChange(complaint, "OPEN", note, residentId, "RESIDENT");
    }

    /** Callers have already checked that the move is allowed for them. */
    private Complaint applyStatusChange(Complaint complaint, String newStatus, String note, UUID actorId, String actorType) {
        String oldStatus = complaint.getStatus();
        OffsetDateTime now = OffsetDateTime.now();
        switch (newStatus) {
            case "OPEN" -> {
                complaint.setResolvedAt(null);
                complaint.setClosedAt(null);
            }
            case "RESOLVED" -> {
                complaint.setResolvedAt(now);
                complaint.setResolutionNotes(note);
            }
            case "CLOSED" -> {
                complaint.setClosedAt(now);
                // Closing without resolving still starts the resident's 7-day reopen window.
                if (complaint.getResolvedAt() == null) {
                    complaint.setResolvedAt(now);
                }
            }
            default -> { }
        }

        complaint.setStatus(newStatus);
        complaint = complaintRepository.save(complaint);

        addTimelineEntry(complaint.getId(), actorId, actorType, "STATUS_CHANGE", oldStatus, newStatus, note);

        if ("ADMIN".equals(actorType)) {
            // Status changes also go to the resident's email (HD-008, NT-005).
            notifyResident(complaint, "COMPLAINT_UPDATED",
                    "Complaint " + complaint.getTicketId() + " Status Updated",
                    "Status changed from " + oldStatus + " to " + newStatus, true);
        }
        return complaint;
    }

    /** Active staff of this society who can be given a complaint. */
    public List<Admin> getAssignableStaff(UUID societyId) {
        return adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(societyId, "ACTIVE", ASSIGNABLE_ROLES);
    }

    /** Assigns the complaint to an active admin of the same society, or unassigns it when assigneeId is null. */
    @Auditable(module = "HELPDESK", action = "ASSIGN_COMPLAINT")
    @Transactional
    public Complaint assignComplaint(UUID societyId, UUID complaintId, UUID assigneeId, UUID assigningAdminId) {
        Complaint complaint = getComplaintOwnedBySociety(societyId, complaintId);
        if ("CLOSED".equals(complaint.getStatus())) {
            throw new BadRequestException("A closed complaint cannot be reassigned. Reopen it first.");
        }

        String note;
        if (assigneeId == null) {
            if (complaint.getAssignedTo() == null) {
                return complaint;
            }
            complaint.setAssignedTo(null);
            note = "Unassigned";
        } else {
            Admin assignee = adminRepository.findByIdAndSocietyId(assigneeId, societyId)
                    .filter(a -> "ACTIVE".equals(a.getStatus()) && ASSIGNABLE_ROLES.contains(a.getRole()))
                    .orElseThrow(() -> new BadRequestException("Assignee must be an active admin of this society"));
            if (assigneeId.equals(complaint.getAssignedTo())) {
                return complaint;
            }
            complaint.setAssignedTo(assigneeId);
            note = "Assigned to " + assignee.getFullName();
        }

        complaint = complaintRepository.save(complaint);
        addTimelineEntry(complaintId, assigningAdminId, "ADMIN", "ASSIGNMENT", null, null, note);
        if (assigneeId != null) {
            notifyAdmin(complaint, assigneeId, "COMPLAINT_ASSIGNED",
                    "Complaint " + complaint.getTicketId() + " assigned to you",
                    complaint.getTitle());
        }
        return complaint;
    }

    private static void requireCommentable(Complaint complaint, String comment) {
        if (comment == null || comment.isBlank()) {
            throw new BadRequestException("Write a comment first");
        }
        if ("CLOSED".equals(complaint.getStatus())) {
            throw new BadRequestException("This complaint is closed, so nobody would see a new comment. "
                    + "Its resident can reopen it within 7 days, or raise a new one.");
        }
    }

    // Admin-facing comment: verifies the complaint belongs to the admin's society.
    @Auditable(module = "HELPDESK", action = "ADD_COMMENT")
    @Transactional
    public void addComment(UUID societyId, UUID complaintId, String comment, UUID actorId, String actorType) {
        Complaint complaint = getComplaintOwnedBySociety(societyId, complaintId);
        requireCommentable(complaint, comment);
        addTimelineEntry(complaintId, actorId, actorType, "COMMENT", null, null, comment);
        notifyResident(complaint, "COMPLAINT_COMMENT",
                "New reply on complaint " + complaint.getTicketId(), comment, false);
    }

    // Resident-facing comment: verifies the resident owns the complaint.
    @Auditable(module = "HELPDESK", action = "ADD_COMMENT")
    @Transactional
    public void addCommentAsResident(UUID residentId, UUID complaintId, String comment) {
        Complaint complaint = getComplaintOwnedByResident(residentId, complaintId);
        requireCommentable(complaint, comment);
        addTimelineEntry(complaintId, residentId, "RESIDENT", "COMMENT", null, null, comment);

        String title = "Resident replied on complaint " + complaint.getTicketId();
        UUID assignee = complaint.getAssignedTo();
        boolean assigneeActive = assignee != null && adminRepository.findByIdAndSocietyId(assignee, complaint.getSocietyId())
                .filter(a -> "ACTIVE".equals(a.getStatus()) && ASSIGNABLE_ROLES.contains(a.getRole()))
                .isPresent();
        if (assigneeActive) {
            notifyAdmin(complaint, assignee, "COMPLAINT_COMMENT", title, comment);
        } else {
            // Unassigned, or the assignee has since been deactivated: tell everyone who can pick it up.
            notifyAllAdmins(complaint, "COMPLAINT_COMMENT", title, comment);
        }
    }

    /**
     * Notifications follow the account: a resident whose account is inactive gets nothing. Every
     * admin path already reaches only ACTIVE admins (assignment refuses inactive ones, comments
     * check the assignee, broadcasts query ACTIVE).
     */
    private void notifyResident(Complaint complaint, String type, String title, String body, boolean email) {
        com.apartmentledger.auth.entity.Resident resident = residentRepository.findById(complaint.getResidentId())
                .filter(r -> "ACTIVE".equals(r.getStatus()))
                .orElse(null);
        if (resident == null) {
            log.debug("Not notifying inactive resident {} about complaint {}", complaint.getResidentId(), complaint.getId());
            return;
        }
        notificationService.sendNotification(complaint.getSocietyId(), complaint.getResidentId(), "RESIDENT",
                type, title, body, "/resident/helpdesk/" + complaint.getId(), email ? resident.getEmail() : null);
    }

    /** Links to the complaint itself; the web page falls back to the list if it no longer exists. */
    private void notifyAdmin(Complaint complaint, UUID adminId, String type, String title, String body) {
        notificationService.sendNotification(complaint.getSocietyId(), adminId, "ADMIN",
                type, title, body, "/admin/helpdesk/" + complaint.getId(), null);
    }

    /** Every ACTIVE SUPER_ADMIN and ADMIN of the complaint's society. */
    private void notifyAllAdmins(Complaint complaint, String type, String title, String body) {
        for (Admin admin : getAssignableStaff(complaint.getSocietyId())) {
            notifyAdmin(complaint, admin.getId(), type, title, body);
        }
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
        Map<String, Long> byStatus = complaintRepository.countByStatus(societyId).stream()
                .collect(Collectors.toMap(ComplaintRepository.GroupCount::getGroupKey, ComplaintRepository.GroupCount::getGroupSize));
        Map<UUID, Long> openByCategory = complaintRepository.countOpenByCategory(societyId).stream()
                .collect(Collectors.toMap(ComplaintRepository.GroupCount::getGroupKey, ComplaintRepository.GroupCount::getGroupSize));
        Double averageHours = complaintRepository.averageResolutionHours(societyId);

        HelpdeskAnalyticsResponse response = new HelpdeskAnalyticsResponse();
        response.setSocietyId(societyId);
        response.setTotalComplaints(byStatus.values().stream().mapToLong(Long::longValue).sum());
        response.setOpenComplaints(byStatus.getOrDefault("OPEN", 0L));
        response.setInProgressComplaints(byStatus.getOrDefault("IN_PROGRESS", 0L));
        response.setResolvedComplaints(byStatus.getOrDefault("RESOLVED", 0L));
        response.setClosedComplaints(byStatus.getOrDefault("CLOSED", 0L));
        response.setOpenComplaintsByCategory(openByCategory);
        response.setAverageResolutionTimeHours(averageHours == null ? 0.0 : averageHours);
        
        return response;
    }
}
