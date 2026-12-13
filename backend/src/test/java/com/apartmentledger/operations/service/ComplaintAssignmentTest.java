package com.apartmentledger.operations.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.operations.entity.Complaint;
import com.apartmentledger.operations.entity.ComplaintTimeline;
import com.apartmentledger.operations.repository.ComplaintCategoryRepository;
import com.apartmentledger.operations.repository.ComplaintRepository;
import com.apartmentledger.operations.repository.ComplaintTimelineRepository;
import com.apartmentledger.operations.repository.HelpdeskAttachmentRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ComplaintAssignmentTest {

    @Mock ComplaintRepository complaintRepository;
    @Mock ComplaintCategoryRepository categoryRepository;
    @Mock ComplaintTimelineRepository timelineRepository;
    @Mock HelpdeskAttachmentRepository attachmentRepository;
    @Mock S3StorageService s3StorageService;
    @Mock NotificationService notificationService;
    @Mock AdminRepository adminRepository;
    @Mock com.apartmentledger.auth.repository.ResidentRepository residentRepository;
    @Mock com.apartmentledger.auth.repository.SocietyRepository societyRepository;

    ComplaintService service;
    UUID societyId = UUID.randomUUID();
    UUID complaintId = UUID.randomUUID();
    UUID actorId = UUID.randomUUID();
    UUID assigneeId = UUID.randomUUID();
    Complaint complaint;

    @BeforeEach
    void setUp() {
        service = new ComplaintService(complaintRepository, categoryRepository, timelineRepository,
                attachmentRepository, s3StorageService, notificationService, adminRepository, residentRepository,
                societyRepository);
        complaint = new Complaint();
        complaint.setId(complaintId);
        complaint.setSocietyId(societyId);
        complaint.setStatus("OPEN");
        when(complaintRepository.findById(complaintId)).thenReturn(Optional.of(complaint));
    }

    private Admin admin(UUID id, String role, String status) {
        Admin a = new Admin();
        a.setId(id);
        a.setSocietyId(societyId);
        a.setFullName("Ravi Kumar");
        a.setRole(role);
        a.setStatus(status);
        return a;
    }

    @Test
    void assignsToActiveAdminOfSameSocietyAndNamesThemInTheTimeline() {
        when(adminRepository.findByIdAndSocietyId(assigneeId, societyId)).thenReturn(Optional.of(admin(assigneeId, "ADMIN", "ACTIVE")));
        when(complaintRepository.save(any(Complaint.class))).thenAnswer(i -> i.getArgument(0));

        Complaint result = service.assignComplaint(societyId, complaintId, assigneeId, actorId);

        assertEquals(assigneeId, result.getAssignedTo());
        ArgumentCaptor<ComplaintTimeline> entry = ArgumentCaptor.forClass(ComplaintTimeline.class);
        verify(timelineRepository).save(entry.capture());
        assertEquals("ASSIGNMENT", entry.getValue().getAction());
        assertEquals("Assigned to Ravi Kumar", entry.getValue().getNote());
    }

    @Test
    void rejectsAnAdminFromAnotherSociety() {
        when(adminRepository.findByIdAndSocietyId(assigneeId, societyId)).thenReturn(Optional.empty());

        assertThrows(BadRequestException.class, () -> service.assignComplaint(societyId, complaintId, assigneeId, actorId));
        verify(complaintRepository, never()).save(any());
    }

    @Test
    void rejectsInactiveOrNonWorkingStaff() {
        when(adminRepository.findByIdAndSocietyId(assigneeId, societyId)).thenReturn(Optional.of(admin(assigneeId, "ADMIN", "INACTIVE")));
        assertThrows(BadRequestException.class, () -> service.assignComplaint(societyId, complaintId, assigneeId, actorId));

        when(adminRepository.findByIdAndSocietyId(assigneeId, societyId)).thenReturn(Optional.of(admin(assigneeId, "AUDITOR", "ACTIVE")));
        assertThrows(BadRequestException.class, () -> service.assignComplaint(societyId, complaintId, assigneeId, actorId));
    }

    @Test
    void rejectsReassigningAClosedComplaint() {
        complaint.setStatus("CLOSED");
        assertThrows(BadRequestException.class, () -> service.assignComplaint(societyId, complaintId, assigneeId, actorId));
        verify(complaintRepository, never()).save(any());
    }

    @Test
    void nullAssigneeUnassigns() {
        complaint.setAssignedTo(assigneeId);
        when(complaintRepository.save(any(Complaint.class))).thenAnswer(i -> i.getArgument(0));

        Complaint result = service.assignComplaint(societyId, complaintId, null, actorId);

        assertNull(result.getAssignedTo());
        ArgumentCaptor<ComplaintTimeline> entry = ArgumentCaptor.forClass(ComplaintTimeline.class);
        verify(timelineRepository).save(entry.capture());
        assertEquals("Unassigned", entry.getValue().getNote());
    }

    @Test
    void assigningTheSamePersonAgainWritesNothing() {
        complaint.setAssignedTo(assigneeId);
        when(adminRepository.findByIdAndSocietyId(assigneeId, societyId)).thenReturn(Optional.of(admin(assigneeId, "ADMIN", "ACTIVE")));

        service.assignComplaint(societyId, complaintId, assigneeId, actorId);

        verify(complaintRepository, never()).save(any());
        verify(timelineRepository, never()).save(any());
    }
}
