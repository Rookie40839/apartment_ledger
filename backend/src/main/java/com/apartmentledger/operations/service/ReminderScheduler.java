package com.apartmentledger.operations.service;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.rls.TenantContext;
import com.apartmentledger.operations.entity.Meeting;
import com.apartmentledger.operations.entity.MeetingRsvp;
import com.apartmentledger.operations.repository.ComplaintRepository;
import com.apartmentledger.operations.repository.MeetingRepository;
import com.apartmentledger.operations.repository.MeetingRsvpRepository;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Reminders (NT-002, NT-003, MT-002 / NT-007) and the admin digest (NT-009). Every job runs per
 * society with TenantContext set, like AccountingScheduler, and sends each reminder once only:
 * {@link NotificationDispatchLog#claim} records it first and a repeat is skipped.
 * Times are IST. Delivery is in-app + email, and push through NotificationService when enabled.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReminderScheduler {

    static final List<String> NOT_YET_DUE = List.of("PENDING", "PARTIALLY_PAID");
    static final List<String> UNPAID = List.of("PENDING", "PARTIALLY_PAID", "OVERDUE");
    static final List<Integer> OVERDUE_DAYS = List.of(1, 7, 15);
    static final List<String> DIGEST_ROLES = List.of("ADMIN", "SUPER_ADMIN");
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH);

    private final SocietyRepository societyRepository;
    private final BillRepository billRepository;
    private final PaymentRepository paymentRepository;
    private final com.apartmentledger.accounting.repository.LedgerEntryRepository ledgerEntryRepository;
    private final com.apartmentledger.accounting.repository.PaymentSubmissionRepository submissionRepository;
    private final ComplaintRepository complaintRepository;
    private final MeetingRepository meetingRepository;
    private final MeetingRsvpRepository meetingRsvpRepository;
    private final ResidentRepository residentRepository;
    private final AdminRepository adminRepository;
    private final NotificationService notificationService;
    private final NotificationDispatchLog dispatchLog;
    private final TransactionTemplate transactionTemplate;

    // ---- the jobs ----

    /** NT-002: 08:00 IST, unpaid bills due in exactly 3 days. Not while a payment for the bill waits for the committee. */
    @Scheduled(cron = "0 0 8 * * *", zone = AppTime.ZONE_ID)
    @SchedulerLock(name = "billDueReminders", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void sendDueReminders() {
        forEachSociety("bill due reminders", this::sendDueRemindersForSociety);
    }

    /** NT-003: 08:00 IST, unpaid bills 1, 7 and 15 days past due. Not while a payment for the bill waits. */
    @Scheduled(cron = "0 0 8 * * *", zone = AppTime.ZONE_ID)
    @SchedulerLock(name = "billOverdueReminders", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void sendOverdueReminders() {
        forEachSociety("bill overdue reminders", this::sendOverdueRemindersForSociety);
    }

    /** MT-002 / NT-007: hourly, meetings starting 23 to 24 hours from the top of this hour. */
    @Scheduled(cron = "0 0 * * * *", zone = AppTime.ZONE_ID)
    @SchedulerLock(name = "meetingReminders", lockAtMostFor = "PT20M", lockAtLeastFor = "PT1M")
    public void sendMeetingReminders() {
        forEachSociety("meeting reminders", this::sendMeetingRemindersForSociety);
    }

    /** NT-009: 20:00 IST, today's payments and complaints and the week's dues, to the committee. */
    @Scheduled(cron = "0 0 20 * * *", zone = AppTime.ZONE_ID)
    @SchedulerLock(name = "adminDigest", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void sendAdminDigest() {
        forEachSociety("admin digest", this::sendAdminDigestForSociety);
    }

    /** One society failing does not stop the others. */
    private void forEachSociety(String job, Consumer<UUID> work) {
        for (Society society : societyRepository.findAll()) {
            TenantContext.setTenantId(society.getId().toString());
            try {
                work.accept(society.getId());
            } catch (RuntimeException e) {
                log.error("{} failed for society {}", job, society.getId(), e);
            } finally {
                TenantContext.clear();
            }
        }
    }

    // ---- per society (TenantContext already set) ----

    public void sendDueRemindersForSociety(UUID societyId) {
        LocalDate today = AppTime.today();
        LocalDate due = today.plusDays(3);
        transactionTemplate.executeWithoutResult(status -> {
            Set<UUID> waiting = paymentRepository.findWaitingBillIds(societyId);
            for (Bill bill : billRepository.findBySocietyIdAndDueDateAndStatusIn(societyId, due, NOT_YET_DUE)) {
                long outstanding = outstanding(bill);
                if (outstanding <= 0 || waiting.contains(bill.getId())) continue;
                notifyFlat(bill, "BILL_DUE_3D", today, "BILL_DUE_REMINDER",
                        "Maintenance due in 3 days",
                        rupees(outstanding) + " for " + MONTH.format(bill.getBillingMonth())
                                + " is due on " + DAY.format(bill.getDueDate()) + ".");
            }
        });
    }

    public void sendOverdueRemindersForSociety(UUID societyId) {
        LocalDate today = AppTime.today();
        transactionTemplate.executeWithoutResult(status -> {
            Set<UUID> waiting = paymentRepository.findWaitingBillIds(societyId);
            for (int days : OVERDUE_DAYS) {
                for (Bill bill : billRepository.findBySocietyIdAndDueDateAndStatusIn(societyId, today.minusDays(days), UNPAID)) {
                    long outstanding = outstanding(bill);
                    if (outstanding <= 0 || waiting.contains(bill.getId())) continue;
                    notifyFlat(bill, "BILL_OVERDUE_" + days + "D", today, "BILL_OVERDUE_REMINDER",
                            "Maintenance overdue",
                            rupees(outstanding) + " for " + MONTH.format(bill.getBillingMonth()) + " was due on "
                                    + DAY.format(bill.getDueDate()) + " (" + days + (days == 1 ? " day" : " days")
                                    + " ago). Late fees may apply.");
                }
            }
        });
    }

    public void sendMeetingRemindersForSociety(UUID societyId) {
        ZonedDateTime hour = AppTime.now().truncatedTo(ChronoUnit.HOURS);
        LocalDate today = hour.toLocalDate();
        transactionTemplate.executeWithoutResult(status -> {
            List<Meeting> meetings = meetingRepository.findBySocietyIdAndScheduledAtGreaterThanEqualAndScheduledAtLessThan(
                    societyId, hour.plusHours(23).toOffsetDateTime(), hour.plusHours(24).toOffsetDateTime());
            if (meetings.isEmpty()) return;
            List<Resident> residents = residentRepository.findBySocietyIdAndStatus(societyId, "ACTIVE");
            for (Meeting meeting : meetings) {
                // Residents who said they are not coming are not reminded.
                Set<UUID> declined = meetingRsvpRepository.findByMeetingId(meeting.getId()).stream()
                        .filter(r -> "NOT_ATTENDING".equals(r.getResponse()))
                        .map(MeetingRsvp::getResidentId)
                        .collect(Collectors.toSet());
                String when = WHEN.format(meeting.getScheduledAt().atZoneSameInstant(AppTime.ZONE));
                String body = meeting.getTitle() + " is tomorrow, " + when
                        + (meeting.getVenue() == null || meeting.getVenue().isBlank() ? "." : ", at " + meeting.getVenue() + ".");
                for (Resident resident : residents) {
                    if (declined.contains(resident.getId())) continue;
                    if (!dispatchLog.claim(societyId, "MEETING_24H", meeting.getId(), resident.getId(), today)) continue;
                    notificationService.sendNotification(societyId, resident.getId(), "RESIDENT", "MEETING_REMINDER",
                            "Meeting tomorrow", body, "/resident/community", resident.getEmail());
                }
            }
        });
    }

    public void sendAdminDigestForSociety(UUID societyId) {
        LocalDate today = AppTime.today();
        ZonedDateTime startOfDay = today.atStartOfDay(AppTime.ZONE);
        transactionTemplate.executeWithoutResult(status -> {
            // F2: only new money counts as received. An ADVANCE payment spends credit the flat already had; that
            // credit was counted when it came in, so it gets its own line here and is not counted again.
            List<Payment> confirmed = paymentRepository.findConfirmedSince(societyId, startOfDay);
            List<Payment> payments = confirmed.stream().filter(p -> !"ADVANCE".equals(p.getPaymentMethod())).toList();
            long creditSpentPaise = confirmed.stream().filter(p -> "ADVANCE".equals(p.getPaymentMethod()))
                    .mapToLong(Payment::getAmountPaise).sum();
            long creditInPaise = ledgerEntryRepository.sumCreditFromBankSince(societyId, startOfDay);
            long toConfirm = submissionRepository.countBySocietyIdAndStatus(societyId, "SUBMITTED");
            long paidPaise = payments.stream().mapToLong(Payment::getAmountPaise).sum() + creditInPaise;
            long complaints = complaintRepository.countBySocietyIdAndCreatedAtGreaterThanEqual(
                    societyId, startOfDay.toOffsetDateTime());
            // The next 7 days, today included.
            long dueSoon = billRepository.countBySocietyIdAndDueDateBetweenAndStatusIn(
                    societyId, today, today.plusDays(6), UNPAID);
            if (confirmed.isEmpty() && creditInPaise == 0 && complaints == 0 && dueSoon == 0 && toConfirm == 0) return;

            String body = payments.size() + (payments.size() == 1 ? " payment" : " payments") + " received today ("
                    + rupees(paidPaise) + "), " + complaints + (complaints == 1 ? " new complaint" : " new complaints")
                    + ", " + dueSoon + (dueSoon == 1 ? " bill" : " bills") + " due in the next 7 days."
                    + (creditSpentPaise == 0 ? "" : " " + rupees(creditSpentPaise) + " of flats' credit paid bills.")
                    + (toConfirm == 0 ? "" : " " + toConfirm
                        + (toConfirm == 1 ? " payment is" : " payments are") + " waiting for you to confirm.");
            for (Admin admin : adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(societyId, "ACTIVE", DIGEST_ROLES)) {
                if (!dispatchLog.claim(societyId, "ADMIN_DIGEST", societyId, admin.getId(), today)) continue;
                notificationService.sendNotification(societyId, admin.getId(), "ADMIN", "ADMIN_DIGEST",
                        "Today at your society", body, "/admin", admin.getEmail());
            }
        });
    }

    // ---- helpers ----

    /** Every ACTIVE resident of the bill's flat, as PaymentService.publishPaymentReceived does. */
    private void notifyFlat(Bill bill, String kind, LocalDate today, String type, String title, String body) {
        for (Resident resident : residentRepository.findByFlatIdAndStatus(bill.getFlatId(), "ACTIVE")) {
            if (!dispatchLog.claim(bill.getSocietyId(), kind, bill.getId(), resident.getId(), today)) continue;
            notificationService.sendNotification(bill.getSocietyId(), resident.getId(), "RESIDENT", type, title, body,
                    "/resident/dues/bill/" + bill.getId(), resident.getEmail());
        }
    }

    private static long outstanding(Bill bill) {
        return bill.outstandingPaise();
    }

    static String rupees(long paise) {
        return String.format("Rs. %d.%02d", paise / 100, paise % 100);
    }
}
