package com.apartmentledger.operations.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.operations.entity.Meeting;
import com.apartmentledger.operations.entity.MeetingRsvp;
import com.apartmentledger.operations.repository.ComplaintRepository;
import com.apartmentledger.operations.repository.MeetingRepository;
import com.apartmentledger.operations.repository.MeetingRsvpRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FT1. The clock is fixed at 2026-12-13 08:00 IST (02:30 UTC). Each job picks the right bills or
 * meetings, and running it twice sends once. The dispatch log here is an in-memory stand-in for the
 * notification_dispatch table; NotificationDispatchIT checks the real table.
 */
@ExtendWith(MockitoExtension.class)
class ReminderSchedulerTest {

    static final Instant EIGHT_AM_IST = Instant.parse("2026-12-13T02:30:00Z");
    static final LocalDate TODAY = LocalDate.of(2026, 12, 13);

    @Mock SocietyRepository societyRepository;
    @Mock BillRepository billRepository;
    @Mock PaymentRepository paymentRepository;
    @Mock com.apartmentledger.accounting.repository.LedgerEntryRepository ledgerEntryRepository;
    @Mock com.apartmentledger.accounting.repository.PaymentSubmissionRepository submissionRepository;
    @Mock ComplaintRepository complaintRepository;
    @Mock MeetingRepository meetingRepository;
    @Mock MeetingRsvpRepository meetingRsvpRepository;
    @Mock ResidentRepository residentRepository;
    @Mock AdminRepository adminRepository;
    @Mock NotificationService notificationService;
    @Mock NotificationDispatchLog dispatchLog;
    @Mock TransactionTemplate transactionTemplate;

    ReminderScheduler scheduler;
    final UUID societyId = UUID.randomUUID();
    final UUID flatId = UUID.randomUUID();
    final Set<String> dispatched = new HashSet<>();
    final List<Bill> bills = new ArrayList<>();
    Resident owner;
    Resident tenant;

    @BeforeEach
    void setUp() {
        AppTime.useClock(Clock.fixed(EIGHT_AM_IST, ZoneOffset.UTC));
        scheduler = new ReminderScheduler(societyRepository, billRepository, paymentRepository, ledgerEntryRepository,
                submissionRepository, complaintRepository,
                meetingRepository, meetingRsvpRepository, residentRepository, adminRepository, notificationService,
                dispatchLog, transactionTemplate);
        lenient().doAnswer(i -> {
            Consumer<Object> action = i.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
        lenient().when(dispatchLog.claim(any(), anyString(), any(), any(), any())).thenAnswer(i ->
                dispatched.add(i.getArgument(1) + "|" + i.getArgument(2) + "|" + i.getArgument(3) + "|" + i.getArgument(4)));
        lenient().when(billRepository.findBySocietyIdAndDueDateAndStatusIn(eq(societyId), any(), any())).thenAnswer(i -> {
            LocalDate due = i.getArgument(1);
            List<String> statuses = i.getArgument(2);
            return bills.stream().filter(b -> b.getDueDate().equals(due) && statuses.contains(b.getStatus())).toList();
        });
        owner = resident("owner@x.test");
        tenant = resident("tenant@x.test");
        lenient().when(residentRepository.findByFlatIdAndStatus(flatId, "ACTIVE")).thenReturn(List.of(owner, tenant));
    }

    @AfterEach
    void realClock() {
        AppTime.useSystemClock();
    }

    private Resident resident(String email) {
        Resident r = new Resident();
        r.setId(UUID.randomUUID());
        r.setSocietyId(societyId);
        r.setFlatId(flatId);
        r.setEmail(email);
        r.setStatus("ACTIVE");
        return r;
    }

    private Bill bill(LocalDate due, String status, long total, long paid) {
        Bill b = new Bill();
        b.setId(UUID.randomUUID());
        b.setSocietyId(societyId);
        b.setFlatId(flatId);
        b.setBillingMonth(due.withDayOfMonth(1));
        b.setDueDate(due);
        b.setStatus(status);
        b.setTotalPaise(total);
        b.setAmountPaidPaise(paid);
        bills.add(b);
        return b;
    }

    private void sentTo(Resident r, String type, UUID billId, int times) {
        verify(notificationService, times(times)).sendNotification(eq(societyId), eq(r.getId()), eq("RESIDENT"), eq(type),
                anyString(), anyString(), eq("/resident/dues/bill/" + billId), eq(r.getEmail()));
    }

    // ---- NT-002 ----

    @Test
    void dueReminder_billsDueInExactlyThreeDays_unpaid_everyActiveResidentOfTheFlat_once() {
        Bill dueIn3 = bill(TODAY.plusDays(3), "PENDING", 500_000L, 0L);
        Bill partPaid = bill(TODAY.plusDays(3), "PARTIALLY_PAID", 500_000L, 200_000L);
        Bill dueIn2 = bill(TODAY.plusDays(2), "PENDING", 500_000L, 0L);
        Bill dueIn4 = bill(TODAY.plusDays(4), "PENDING", 500_000L, 0L);
        Bill paid = bill(TODAY.plusDays(3), "PAID", 500_000L, 500_000L);

        scheduler.sendDueRemindersForSociety(societyId);
        scheduler.sendDueRemindersForSociety(societyId); // second run: nothing new

        for (Resident r : List.of(owner, tenant)) {
            sentTo(r, "BILL_DUE_REMINDER", dueIn3.getId(), 1);
            sentTo(r, "BILL_DUE_REMINDER", partPaid.getId(), 1);
            sentTo(r, "BILL_DUE_REMINDER", dueIn2.getId(), 0);
            sentTo(r, "BILL_DUE_REMINDER", dueIn4.getId(), 0);
            sentTo(r, "BILL_DUE_REMINDER", paid.getId(), 0);
        }
        verify(notificationService).sendNotification(any(), eq(owner.getId()), any(), any(), anyString(),
                argThat(body -> body.contains("Rs. 3000.00") && body.contains("16 Dec 2026")),
                eq("/resident/dues/bill/" + partPaid.getId()), any());
    }

    // ---- NT-003 ----

    @Test
    void overdueReminder_billsOneSevenAndFifteenDaysPastDue_unpaid_once() {
        Bill d1 = bill(TODAY.minusDays(1), "OVERDUE", 500_000L, 0L);
        Bill d7 = bill(TODAY.minusDays(7), "PARTIALLY_PAID", 500_000L, 100_000L);
        Bill d15 = bill(TODAY.minusDays(15), "OVERDUE", 500_000L, 0L);
        Bill d2 = bill(TODAY.minusDays(2), "OVERDUE", 500_000L, 0L);
        Bill d16 = bill(TODAY.minusDays(16), "OVERDUE", 500_000L, 0L);
        Bill paid7 = bill(TODAY.minusDays(7), "PAID", 500_000L, 500_000L);

        scheduler.sendOverdueRemindersForSociety(societyId);
        scheduler.sendOverdueRemindersForSociety(societyId);

        for (Resident r : List.of(owner, tenant)) {
            for (Bill b : List.of(d1, d7, d15)) sentTo(r, "BILL_OVERDUE_REMINDER", b.getId(), 1);
            for (Bill b : List.of(d2, d16, paid7)) sentTo(r, "BILL_OVERDUE_REMINDER", b.getId(), 0);
        }
        assertTrue(dispatched.stream().anyMatch(k -> k.startsWith("BILL_OVERDUE_15D|" + d15.getId())));
    }

    @Test
    void theDailyJobVisitsEverySociety() {
        com.apartmentledger.auth.entity.Society s = new com.apartmentledger.auth.entity.Society();
        s.setId(societyId);
        when(societyRepository.findAll()).thenReturn(List.of(s));
        Bill d1 = bill(TODAY.minusDays(1), "OVERDUE", 500_000L, 0L);

        scheduler.sendOverdueReminders();

        sentTo(owner, "BILL_OVERDUE_REMINDER", d1.getId(), 1);
    }

    /** V4: the resident has paid and waits for the committee; a reminder would be wrong. */
    @Test
    void noReminderWhileAPaymentWaits_andAgainAfterItIsRejected() {
        Bill dueSoon = bill(TODAY.plusDays(3), "PENDING", 500_000L, 0L);
        Bill overdue = bill(TODAY.minusDays(1), "OVERDUE", 500_000L, 0L);
        when(paymentRepository.findWaitingBillIds(societyId)).thenReturn(Set.of(dueSoon.getId(), overdue.getId()));
        scheduler.sendDueRemindersForSociety(societyId);
        scheduler.sendOverdueRemindersForSociety(societyId);
        verifyNoInteractions(notificationService);

        // Rejected: nothing waits any more. The next reminder is the one for 7 days.
        when(paymentRepository.findWaitingBillIds(societyId)).thenReturn(Set.of());
        AppTime.useClock(Clock.fixed(EIGHT_AM_IST.plus(java.time.Duration.ofDays(6)), ZoneOffset.UTC));
        scheduler.sendOverdueRemindersForSociety(societyId);
        sentTo(owner, "BILL_OVERDUE_REMINDER", overdue.getId(), 1);
    }

    // ---- MT-002 / NT-007 ----

    @Test
    void meetingReminder_meetingsStarting23To24HoursAhead_skipsThoseWhoDeclined_once() {
        ZonedDateTime hour = ZonedDateTime.ofInstant(EIGHT_AM_IST, AppTime.ZONE); // 08:00 IST, on the hour
        Meeting inWindow = meeting(hour.plusHours(23).plusMinutes(30));
        Resident declined = resident("no@x.test");
        when(residentRepository.findBySocietyIdAndStatus(societyId, "ACTIVE")).thenReturn(List.of(owner, declined));
        when(meetingRepository.findBySocietyIdAndScheduledAtGreaterThanEqualAndScheduledAtLessThan(
                societyId, hour.plusHours(23).toOffsetDateTime(), hour.plusHours(24).toOffsetDateTime()))
                .thenReturn(List.of(inWindow));
        MeetingRsvp no = new MeetingRsvp();
        no.setMeetingId(inWindow.getId());
        no.setResidentId(declined.getId());
        no.setResponse("NOT_ATTENDING");
        when(meetingRsvpRepository.findByMeetingId(inWindow.getId())).thenReturn(List.of(no));

        scheduler.sendMeetingRemindersForSociety(societyId);
        scheduler.sendMeetingRemindersForSociety(societyId);

        verify(notificationService, times(1)).sendNotification(eq(societyId), eq(owner.getId()), eq("RESIDENT"),
                eq("MEETING_REMINDER"), anyString(), argThat(b -> b.contains("Mon 14 Dec, 7:30 AM") && b.contains("Clubhouse")),
                eq("/resident/community"), eq(owner.getEmail()));
        verify(notificationService, never()).sendNotification(any(), eq(declined.getId()), any(), any(), any(), any(), any(), any());
    }

    @Test
    void meetingReminder_windowIsMeasuredFromTheTopOfTheHour() {
        // The job fires at 08:00:07; the window is still [08:00 + 23h, 08:00 + 24h).
        AppTime.useClock(Clock.fixed(EIGHT_AM_IST.plusSeconds(7), ZoneOffset.UTC));
        ZonedDateTime hour = ZonedDateTime.ofInstant(EIGHT_AM_IST, AppTime.ZONE);

        scheduler.sendMeetingRemindersForSociety(societyId);

        verify(meetingRepository).findBySocietyIdAndScheduledAtGreaterThanEqualAndScheduledAtLessThan(
                societyId, hour.plusHours(23).toOffsetDateTime(), hour.plusHours(24).toOffsetDateTime());
    }

    private Meeting meeting(ZonedDateTime at) {
        Meeting m = new Meeting();
        m.setId(UUID.randomUUID());
        m.setSocietyId(societyId);
        m.setTitle("AGM");
        m.setVenue("Clubhouse");
        m.setScheduledAt(at.toOffsetDateTime());
        return m;
    }

    // ---- NT-009 ----

    @Test
    void adminDigest_goesToActiveAdminsAndSuperAdmins_once() {
        Admin admin = admin("ADMIN");
        Admin superAdmin = admin("SUPER_ADMIN");
        when(adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(societyId, "ACTIVE", ReminderScheduler.DIGEST_ROLES))
                .thenReturn(List.of(admin, superAdmin));
        Payment p = new Payment();
        p.setAmountPaise(250_050L);
        ZonedDateTime startOfDay = TODAY.atStartOfDay(AppTime.ZONE);
        when(paymentRepository.findConfirmedSince(societyId, startOfDay))
                .thenReturn(List.of(p));
        when(complaintRepository.countBySocietyIdAndCreatedAtGreaterThanEqual(societyId, startOfDay.toOffsetDateTime()))
                .thenReturn(2L);
        when(billRepository.countBySocietyIdAndDueDateBetweenAndStatusIn(societyId, TODAY, TODAY.plusDays(6), ReminderScheduler.UNPAID))
                .thenReturn(3L);

        scheduler.sendAdminDigestForSociety(societyId);
        scheduler.sendAdminDigestForSociety(societyId);

        for (Admin a : List.of(admin, superAdmin)) {
            verify(notificationService, times(1)).sendNotification(eq(societyId), eq(a.getId()), eq("ADMIN"),
                    eq("ADMIN_DIGEST"), anyString(),
                    eq("1 payment received today (Rs. 2500.50), 2 new complaints, 3 bills due in the next 7 days."),
                    eq("/admin"), eq(a.getEmail()));
        }
    }

    /** F2: Rs. 500 of credit arrives (a UTR's extra) and pays a bill the same day: received once, spent on its own line. */
    @Test
    void adminDigest_countsCreditThatArrivesAndIsSpentTheSameDayOnce() {
        Admin admin = admin("ADMIN");
        when(adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(societyId, "ACTIVE", ReminderScheduler.DIGEST_ROLES))
                .thenReturn(List.of(admin));
        Payment utr = new Payment();
        utr.setAmountPaise(300_000L);
        utr.setPaymentMethod("UPI");
        Payment fromCredit = new Payment();
        fromCredit.setAmountPaise(50_000L);
        fromCredit.setPaymentMethod("ADVANCE");
        ZonedDateTime startOfDay = TODAY.atStartOfDay(AppTime.ZONE);
        when(paymentRepository.findConfirmedSince(societyId, startOfDay)).thenReturn(List.of(utr, fromCredit));
        when(ledgerEntryRepository.sumCreditFromBankSince(societyId, startOfDay)).thenReturn(50_000L);

        scheduler.sendAdminDigestForSociety(societyId);

        verify(notificationService).sendNotification(eq(societyId), eq(admin.getId()), eq("ADMIN"), eq("ADMIN_DIGEST"), anyString(),
                eq("1 payment received today (Rs. 3500.00), 0 new complaints, 0 bills due in the next 7 days."
                        + " Rs. 500.00 of flats' credit paid bills."),
                eq("/admin"), eq(admin.getEmail()));
    }

    @Test
    void adminDigest_countsPaymentsWaitingForConfirmation() {
        Admin admin = admin("ADMIN");
        when(adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(societyId, "ACTIVE", ReminderScheduler.DIGEST_ROLES))
                .thenReturn(List.of(admin));
        when(paymentRepository.findConfirmedSince(any(), any())).thenReturn(List.of());
        when(submissionRepository.countBySocietyIdAndStatus(societyId, "SUBMITTED")).thenReturn(2L);

        scheduler.sendAdminDigestForSociety(societyId);

        verify(notificationService).sendNotification(eq(societyId), eq(admin.getId()), eq("ADMIN"), eq("ADMIN_DIGEST"), anyString(),
                eq("0 payments received today (Rs. 0.00), 0 new complaints, 0 bills due in the next 7 days."
                        + " 2 payments are waiting for you to confirm."),
                eq("/admin"), eq(admin.getEmail()));
    }

    @Test
    void adminDigest_isSkippedWhenThereIsNothingToSay() {
        lenient().when(adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(any(), any(), any()))
                .thenReturn(List.of(admin("ADMIN")));
        when(paymentRepository.findConfirmedSince(any(), any())).thenReturn(List.of());

        scheduler.sendAdminDigestForSociety(societyId);

        verifyNoInteractions(notificationService);
        assertEquals(0, dispatched.size());
    }

    private Admin admin(String role) {
        Admin a = new Admin();
        a.setId(UUID.randomUUID());
        a.setSocietyId(societyId);
        a.setRole(role);
        a.setStatus("ACTIVE");
        a.setEmail(role.toLowerCase() + "@x.test");
        return a;
    }

    @Test
    void rupeesAreFormattedWithPaise() {
        assertEquals("Rs. 0.05", ReminderScheduler.rupees(5));
        assertEquals("Rs. 1234.50", ReminderScheduler.rupees(123_450));
    }
}
