package com.apartmentledger.operations.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.operations.dto.CreateComplaintRequest;
import com.apartmentledger.operations.entity.Complaint;
import com.apartmentledger.operations.entity.ComplaintCategory;
import com.apartmentledger.operations.repository.ComplaintCategoryRepository;
import com.apartmentledger.operations.repository.ComplaintRepository;
import com.apartmentledger.operations.repository.ComplaintTimelineRepository;
import com.apartmentledger.operations.repository.HelpdeskAttachmentRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ComplaintWorkflowTest {

    @Mock ComplaintRepository complaintRepository;
    @Mock ComplaintCategoryRepository categoryRepository;
    @Mock ComplaintTimelineRepository timelineRepository;
    @Mock HelpdeskAttachmentRepository attachmentRepository;
    @Mock S3StorageService s3StorageService;
    @Mock NotificationService notificationService;
    @Mock AdminRepository adminRepository;
    @Mock com.apartmentledger.auth.repository.ResidentRepository residentRepository;
    @Mock com.apartmentledger.auth.repository.SocietyRepository societyRepository;

    static final String RESIDENT_EMAIL = "res@x.test";
    ComplaintService service;
    UUID societyId = UUID.randomUUID();
    UUID complaintId = UUID.randomUUID();
    UUID residentId = UUID.randomUUID();
    UUID actorId = UUID.randomUUID();
    Complaint complaint;

    @BeforeEach
    void setUp() {
        service = new ComplaintService(complaintRepository, categoryRepository, timelineRepository,
                attachmentRepository, s3StorageService, notificationService, adminRepository, residentRepository,
                societyRepository);
        complaint = new Complaint();
        complaint.setId(complaintId);
        complaint.setSocietyId(societyId);
        complaint.setResidentId(residentId);
        complaint.setTicketId("TKT-1");
        complaint.setStatus("OPEN");
        lenient().when(complaintRepository.findById(complaintId)).thenReturn(Optional.of(complaint));
        lenient().when(complaintRepository.save(any(Complaint.class))).thenAnswer(i -> i.getArgument(0));
        residentAccount("ACTIVE");
        com.apartmentledger.auth.entity.Society society = new com.apartmentledger.auth.entity.Society();
        society.setId(societyId);
        society.setLastTicketSeq(41);
        lenient().when(societyRepository.findByIdForUpdate(societyId)).thenReturn(Optional.of(society));
    }

    private void residentAccount(String status) {
        com.apartmentledger.auth.entity.Resident r = new com.apartmentledger.auth.entity.Resident();
        r.setId(residentId);
        r.setSocietyId(societyId);
        r.setEmail(RESIDENT_EMAIL);
        r.setStatus(status);
        lenient().when(residentRepository.findById(residentId)).thenReturn(Optional.of(r));
    }

    private Admin admin(String role, String status) {
        Admin a = new Admin();
        a.setId(UUID.randomUUID());
        a.setSocietyId(societyId);
        a.setFullName("Staff " + role);
        a.setRole(role);
        a.setStatus(status);
        return a;
    }

    private void notifiedOnce(UUID userId, String userType, String type) {
        verify(notificationService).sendNotification(eq(societyId), eq(userId), eq(userType), eq(type),
                anyString(), any(), anyString(), isNull());
    }

    private void neverNotified(UUID userId) {
        verify(notificationService, never()).sendNotification(any(), eq(userId), any(), any(), any(), any(), any(), any());
    }

    // ---- transitions ----

    static Stream<Arguments> forbiddenTransitions() {
        return Stream.of(
                Arguments.of("OPEN", "OPEN"),
                Arguments.of("OPEN", "RESOLVED"),
                Arguments.of("IN_PROGRESS", "IN_PROGRESS"),
                Arguments.of("IN_PROGRESS", "CLOSED"),
                Arguments.of("RESOLVED", "RESOLVED"),
                Arguments.of("RESOLVED", "IN_PROGRESS"),
                Arguments.of("CLOSED", "CLOSED"),
                Arguments.of("CLOSED", "OPEN"),
                Arguments.of("CLOSED", "IN_PROGRESS"),
                Arguments.of("CLOSED", "RESOLVED"),
                Arguments.of("OPEN", "REOPEN"),
                Arguments.of("CLOSED", "REOPEN"),
                Arguments.of("OPEN", "DONE"),
                Arguments.of("OPEN", "open"),
                Arguments.of("OPEN", null));
    }

    @ParameterizedTest(name = "{0} -> {1} is rejected")
    @MethodSource("forbiddenTransitions")
    void forbiddenTransitionIsABadRequestAndChangesNothing(String from, String to) {
        complaint.setStatus(from);

        assertThrows(BadRequestException.class,
                () -> service.updateStatus(societyId, complaintId, to, "a note", actorId, "ADMIN"));

        assertEquals(from, complaint.getStatus());
        verify(complaintRepository, never()).save(any());
        verifyNoInteractions(timelineRepository, notificationService);
    }

    static Stream<Arguments> allowedTransitions() {
        return Stream.of(
                Arguments.of("OPEN", "IN_PROGRESS"), Arguments.of("OPEN", "CLOSED"),
                Arguments.of("IN_PROGRESS", "RESOLVED"), Arguments.of("IN_PROGRESS", "OPEN"),
                Arguments.of("RESOLVED", "CLOSED"), Arguments.of("RESOLVED", "OPEN"));
    }

    @ParameterizedTest(name = "{0} -> {1} is allowed")
    @MethodSource("allowedTransitions")
    void allowedTransitionIsApplied(String from, String to) {
        complaint.setStatus(from);

        Complaint result = service.updateStatus(societyId, complaintId, to, "note", actorId, "ADMIN");

        assertEquals(to, result.getStatus());
        // Status changes reach the resident's email too (HD-008, NT-005).
        verify(notificationService).sendNotification(eq(societyId), eq(residentId), eq("RESIDENT"),
                eq("COMPLAINT_UPDATED"), anyString(), any(), anyString(), eq(RESIDENT_EMAIL));
    }

    @ParameterizedTest(name = "closing an OPEN complaint with note \"{0}\" is rejected")
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"   "})
    void closingAnOpenComplaintNeedsANote(String note) {
        assertThrows(BadRequestException.class,
                () -> service.updateStatus(societyId, complaintId, "CLOSED", note, actorId, "ADMIN"));
        assertEquals("OPEN", complaint.getStatus());
        verifyNoInteractions(timelineRepository, notificationService);
    }

    @Test
    void closingAResolvedComplaintNeedsNoNote() {
        complaint.setStatus("RESOLVED");
        complaint.setResolvedAt(OffsetDateTime.now());
        assertEquals("CLOSED", service.updateStatus(societyId, complaintId, "CLOSED", null, actorId, "ADMIN").getStatus());
    }

    @Test
    void reopeningClearsResolvedAndClosedTimes() {
        complaint.setStatus("CLOSED");
        complaint.setResolvedAt(OffsetDateTime.now().minusDays(2));
        complaint.setClosedAt(OffsetDateTime.now().minusDays(1));

        service.reopenComplaintAsResident(residentId, complaintId, "still leaking");

        assertNull(complaint.getResolvedAt());
        assertNull(complaint.getClosedAt());
    }

    @Test
    void adminReopeningAResolvedComplaintClearsResolvedAt() {
        complaint.setStatus("RESOLVED");
        complaint.setResolvedAt(OffsetDateTime.now().minusDays(30));

        service.updateStatus(societyId, complaintId, "OPEN", null, actorId, "ADMIN");

        assertNull(complaint.getResolvedAt());
    }

    // ---- close without resolve ----

    @Test
    void closingAnUnresolvedComplaintStampsResolvedAtSoTheResidentCanReopen() {
        service.updateStatus(societyId, complaintId, "CLOSED", "duplicate of TKT-2026-0003", actorId, "ADMIN");

        assertNotNull(complaint.getClosedAt());
        assertEquals(complaint.getClosedAt(), complaint.getResolvedAt());

        Complaint reopened = service.reopenComplaintAsResident(residentId, complaintId, "still leaking");
        assertEquals("OPEN", reopened.getStatus());
    }

    @Test
    void aClosedComplaintAndABlankTextTakeNoComment() {
        complaint.setStatus("CLOSED");
        assertThrows(BadRequestException.class, () -> service.addComment(societyId, complaintId, "hello", actorId, "ADMIN"));
        assertThrows(BadRequestException.class, () -> service.addCommentAsResident(residentId, complaintId, "hello"));
        complaint.setStatus("OPEN");
        assertThrows(BadRequestException.class, () -> service.addComment(societyId, complaintId, " ", actorId, "ADMIN"));
        assertThrows(BadRequestException.class, () -> service.addCommentAsResident(residentId, complaintId, null));
        verify(timelineRepository, never()).save(any());
    }

    @Test
    void aComplaintClosedWithoutWorkDoesNotCountAsResolvedInZeroHours() {
        complaint.setCreatedAt(OffsetDateTime.now().minusHours(1));
        service.updateStatus(societyId, complaintId, "CLOSED", "duplicate", actorId, "ADMIN");
        Complaint worked = new Complaint();
        worked.setStatus("CLOSED");
        worked.setCreatedAt(OffsetDateTime.now().minusHours(20));
        worked.setResolvedAt(worked.getCreatedAt().plusHours(10));
        worked.setClosedAt(worked.getCreatedAt().plusHours(15));
        when(complaintRepository.findBySocietyIdOrderByCreatedAtDesc(societyId)).thenReturn(java.util.List.of(complaint, worked));

        assertEquals(10.0, service.getAnalytics(societyId).getAverageResolutionTimeHours());
    }

    @Test
    void closingAResolvedComplaintKeepsTheOriginalResolvedAt() {
        OffsetDateTime resolved = OffsetDateTime.now().minusDays(2);
        complaint.setStatus("RESOLVED");
        complaint.setResolvedAt(resolved);

        service.updateStatus(societyId, complaintId, "CLOSED", null, actorId, "ADMIN");

        assertEquals(resolved, complaint.getResolvedAt());
    }

    @Test
    void residentCannotReopenAfterSevenDays() {
        complaint.setStatus("CLOSED");
        complaint.setResolvedAt(OffsetDateTime.now().minusDays(8));
        complaint.setClosedAt(complaint.getResolvedAt());

        assertThrows(BadRequestException.class,
                () -> service.reopenComplaintAsResident(residentId, complaintId, "again"));
    }

    @Test
    void residentCannotReopenSomeoneElsesComplaint() {
        complaint.setStatus("RESOLVED");
        complaint.setResolvedAt(OffsetDateTime.now().minusDays(1));

        assertThrows(BadRequestException.class,
                () -> service.reopenComplaintAsResident(UUID.randomUUID(), complaintId, "mine now"));
        assertEquals("RESOLVED", complaint.getStatus());
    }

    @Test
    void anAdminCannotReopenAClosedComplaint_onlyItsResidentCan() {
        complaint.setStatus("CLOSED");
        complaint.setResolvedAt(OffsetDateTime.now().minusDays(1));
        complaint.setClosedAt(complaint.getResolvedAt());

        BadRequestException e = assertThrows(BadRequestException.class,
                () -> service.updateStatus(societyId, complaintId, "OPEN", "back on", actorId, "ADMIN"));
        assertTrue(e.getMessage().contains("only be reopened by its resident"));
        assertEquals("CLOSED", complaint.getStatus());
    }

    @Test
    void newComplaintsTakeTheNextTicketNumberOfTheirSociety() {
        UUID categoryId = UUID.randomUUID();
        ComplaintCategory category = new ComplaintCategory();
        category.setId(categoryId);
        category.setSocietyId(societyId);
        when(categoryRepository.findById(categoryId)).thenReturn(Optional.of(category));
        when(complaintRepository.save(any(Complaint.class))).thenAnswer(i -> {
            Complaint c = i.getArgument(0);
            if (c.getId() == null) c.setId(UUID.randomUUID());
            return c;
        });

        Complaint first = service.createComplaint(societyId,
                new CreateComplaintRequest(categoryId, "Leak", "Water", List.of()), residentId, "A-101", UUID.randomUUID());
        Complaint second = service.createComplaint(societyId,
                new CreateComplaintRequest(categoryId, "Lift", "Stuck", List.of()), residentId, "A-101", UUID.randomUUID());

        int year = com.apartmentledger.common.AppTime.today().getYear();
        assertEquals("TKT-" + year + "-0042", first.getTicketId());
        assertEquals("TKT-" + year + "-0043", second.getTicketId());
    }

    @Test
    void residentReopenDoesNotNotifyTheResidentThemselves() {
        complaint.setStatus("RESOLVED");
        complaint.setResolvedAt(OffsetDateTime.now().minusDays(1));

        service.reopenComplaintAsResident(residentId, complaintId, "again");

        neverNotified(residentId);
    }

    // ---- notifications ----

    @Nested
    class Notifications {

        Admin superAdmin = admin("SUPER_ADMIN", "ACTIVE");
        Admin activeAdmin = admin("ADMIN", "ACTIVE");
        Admin inactiveAdmin = admin("ADMIN", "INACTIVE");

        @BeforeEach
        void staff() {
            // The repository query filters by ACTIVE and role; it returns only the active ones.
            lenient().when(adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(
                            societyId, "ACTIVE", ComplaintService.ASSIGNABLE_ROLES))
                    .thenReturn(List.of(activeAdmin, superAdmin));
        }

        @Test
        void newComplaintNotifiesEveryActiveAdminAndSuperAdmin() {
            UUID categoryId = UUID.randomUUID();
            ComplaintCategory category = new ComplaintCategory();
            category.setId(categoryId);
            category.setSocietyId(societyId);
            when(categoryRepository.findById(categoryId)).thenReturn(Optional.of(category));
            when(complaintRepository.save(any(Complaint.class))).thenAnswer(i -> {
                Complaint c = i.getArgument(0);
                c.setId(UUID.randomUUID());
                return c;
            });

            service.createComplaint(societyId,
                    new CreateComplaintRequest(categoryId, "Leak", "Water from ceiling", List.of()),
                    residentId, "A-101", UUID.randomUUID());

            notifiedOnce(activeAdmin.getId(), "ADMIN", "COMPLAINT_CREATED");
            notifiedOnce(superAdmin.getId(), "ADMIN", "COMPLAINT_CREATED");
            neverNotified(inactiveAdmin.getId());
            neverNotified(residentId);
        }

        @Test
        void assignmentNotifiesOnlyTheAssignee() {
            when(adminRepository.findByIdAndSocietyId(activeAdmin.getId(), societyId)).thenReturn(Optional.of(activeAdmin));

            service.assignComplaint(societyId, complaintId, activeAdmin.getId(), actorId);

            notifiedOnce(activeAdmin.getId(), "ADMIN", "COMPLAINT_ASSIGNED");
            verify(notificationService, times(1)).sendNotification(any(), any(), any(), any(), any(), any(), any(), any());
        }

        @Test
        void unassigningNotifiesNobody() {
            complaint.setAssignedTo(activeAdmin.getId());

            service.assignComplaint(societyId, complaintId, null, actorId);

            verifyNoInteractions(notificationService);
        }

        @Test
        void residentCommentNotifiesTheAssigneeOnly() {
            complaint.setAssignedTo(activeAdmin.getId());
            when(adminRepository.findByIdAndSocietyId(activeAdmin.getId(), societyId)).thenReturn(Optional.of(activeAdmin));

            service.addCommentAsResident(residentId, complaintId, "any update?");

            notifiedOnce(activeAdmin.getId(), "ADMIN", "COMPLAINT_COMMENT");
            neverNotified(superAdmin.getId());
            neverNotified(residentId);
        }

        @Test
        void residentCommentOnUnassignedComplaintNotifiesAllActiveAdmins() {
            service.addCommentAsResident(residentId, complaintId, "any update?");

            notifiedOnce(activeAdmin.getId(), "ADMIN", "COMPLAINT_COMMENT");
            notifiedOnce(superAdmin.getId(), "ADMIN", "COMPLAINT_COMMENT");
            neverNotified(inactiveAdmin.getId());
        }

        @Test
        void residentCommentWithDeactivatedAssigneeGoesToActiveAdminsInstead() {
            complaint.setAssignedTo(inactiveAdmin.getId());
            when(adminRepository.findByIdAndSocietyId(inactiveAdmin.getId(), societyId)).thenReturn(Optional.of(inactiveAdmin));

            service.addCommentAsResident(residentId, complaintId, "any update?");

            neverNotified(inactiveAdmin.getId());
            notifiedOnce(activeAdmin.getId(), "ADMIN", "COMPLAINT_COMMENT");
            notifiedOnce(superAdmin.getId(), "ADMIN", "COMPLAINT_COMMENT");
        }

        @Test
        void adminNotificationsLinkToTheComplaintItself() {
            service.addCommentAsResident(residentId, complaintId, "any update?");

            verify(notificationService).sendNotification(eq(societyId), eq(activeAdmin.getId()), eq("ADMIN"),
                    eq("COMPLAINT_COMMENT"), anyString(), any(), eq("/admin/helpdesk/" + complaintId), isNull());
        }

        @Test
        void anInactiveResidentAccountGetsNoComplaintUpdates() {
            residentAccount("INACTIVE");

            service.addComment(societyId, complaintId, "plumber coming at 4", actorId, "ADMIN");
            service.updateStatus(societyId, complaintId, "IN_PROGRESS", "on it", actorId, "ADMIN");

            neverNotified(residentId);
        }

        @Test
        void aResidentWhoseAccountIsGoneGetsNothing() {
            when(residentRepository.findById(residentId)).thenReturn(Optional.empty());

            service.addComment(societyId, complaintId, "plumber coming at 4", actorId, "ADMIN");

            verifyNoInteractions(notificationService);
        }

        @Test
        void adminCommentNotifiesTheResident() {
            service.addComment(societyId, complaintId, "plumber coming at 4", actorId, "ADMIN");

            notifiedOnce(residentId, "RESIDENT", "COMPLAINT_COMMENT");
            verify(notificationService, times(1)).sendNotification(any(), any(), any(), any(), any(), any(), any(), any());
        }
    }
}
