package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.GenerateBillsRequest;
import com.apartmentledger.accounting.dto.TrialBalanceResponse;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.BillingConfig;
import com.apartmentledger.accounting.entity.LateFeeWaiver;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.BillingConfigRepository;
import com.apartmentledger.accounting.repository.FlatBillingConfigRepository;
import com.apartmentledger.accounting.repository.LateFeeWaiverRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.common.AppTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/**
 * Late fee window, void of a part-paid bill, waiver on a paid bill and billing-month
 * normalisation, run through the real Billing/Ledger/Advance services and the scheduler
 * over an in-memory ledger.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BillingAccountingRulesTest {

    @Mock private BillRepository billRepository;
    @Mock private BillingConfigRepository billingConfigRepository;
    @Mock private com.apartmentledger.auth.repository.AdminRepository adminRepository;
    @Mock private com.apartmentledger.operations.service.NotificationService notificationService;
    @Mock private com.apartmentledger.operations.service.NotificationDispatchLog dispatchLog;
    @Mock private FlatBillingConfigRepository flatBillingConfigRepository;
    @Mock private FlatRepository flatRepository;
    @Mock private ResidentRepository residentRepository;
    @Mock private LateFeeWaiverRepository lateFeeWaiverRepository;
    @Mock private PaymentDetailsService paymentDetailsService;
    @Mock private LedgerEntryRepository ledgerEntryRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private SocietyRepository societyRepository;
    @Mock private TransactionTemplate transactionTemplate;
    @Mock private ApplicationEventPublisher eventPublisher;

    private final List<LedgerEntry> ledger = new ArrayList<>();
    private final List<LateFeeWaiver> waivers = new ArrayList<>();
    private final Map<UUID, Bill> bills = new HashMap<>();

    private LedgerService ledgerService;
    private AdvanceService advanceService;
    private BillingService billingService;
    private LateFeeService lateFeeService;
    private AccountingScheduler scheduler;

    private final UUID societyId = UUID.randomUUID();
    private final UUID flatId = UUID.randomUUID();
    private final UUID adminId = UUID.randomUUID();
    private BillingConfig config;

    @BeforeEach
    void setUp() {
        AdvanceServiceTest.FakeLedger.wire(ledgerEntryRepository, ledger);
        when(billRepository.save(any(Bill.class))).thenAnswer(i -> {
            Bill b = i.getArgument(0);
            if (b.getId() == null) b.setId(UUID.randomUUID());
            bills.put(b.getId(), b);
            return b;
        });
        when(billRepository.findById(any())).thenAnswer(i -> Optional.ofNullable(bills.get(i.getArgument(0))));
        when(billRepository.findByIdForUpdate(any())).thenAnswer(i -> Optional.ofNullable(bills.get(i.getArgument(0))));
        when(billRepository.findByFlatIdAndBillingMonthAndBillTypeAndStatusNot(any(), any(), any(), any())).thenAnswer(i -> bills.values().stream()
                .filter(b -> b.getFlatId().equals(i.getArgument(0)) && b.getBillingMonth().equals(i.getArgument(1))
                        && b.getBillType().equals(i.getArgument(2)) && !b.getStatus().equals(i.getArgument(3)))
                .findFirst());
        when(billRepository.findBySocietyIdAndStatusIn(any(), any())).thenAnswer(i -> {
            List<String> statuses = i.getArgument(1);
            return bills.values().stream().filter(b -> statuses.contains(b.getStatus())).toList();
        });
        when(lateFeeWaiverRepository.save(any(LateFeeWaiver.class))).thenAnswer(i -> {
            waivers.add(i.getArgument(0));
            return i.getArgument(0);
        });
        when(lateFeeWaiverRepository.findByBillId(any())).thenAnswer(i -> waivers.stream()
                .filter(w -> w.getBillId().equals(i.getArgument(0))).toList());

        config = new BillingConfig();
        config.setSocietyId(societyId);
        config.setDefaultMaintenancePaise(500_000L);
        config.setDueDayOfMonth(10);
        config.setLateFeeType("FLAT");
        config.setLateFeeValuePaise(10_000L);
        when(billingConfigRepository.findBySocietyId(societyId)).thenReturn(Optional.of(config));

        Flat flat = new Flat();
        flat.setFlatNumber("101");
        flat.setId(flatId);
        flat.setSocietyId(societyId);
        when(flatRepository.findBySocietyId(societyId)).thenReturn(List.of(flat));
        when(residentRepository.findByFlatId(any())).thenReturn(List.of());

        Society society = new Society();
        society.setId(societyId);
        when(societyRepository.findAll()).thenReturn(List.of(society));
        doAnswer(i -> {
            Consumer<Object> action = i.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        ledgerService = new LedgerService(ledgerEntryRepository);
        advanceService = new AdvanceService(ledgerService, ledgerEntryRepository, billRepository, paymentRepository,
                AdvanceServiceTest.FakeLedger.flats(societyId));
        billingService = new BillingService(billRepository, billingConfigRepository, flatBillingConfigRepository,
                flatRepository, residentRepository, ledgerService, advanceService, lateFeeWaiverRepository,
                paymentDetailsService, paymentRepository, eventPublisher);
        lateFeeService = new LateFeeService(billRepository, billingConfigRepository, ledgerService, ledgerEntryRepository,
                lateFeeWaiverRepository);
        scheduler = new AccountingScheduler(billRepository, billingConfigRepository, ledgerService, paymentRepository,
                lateFeeService, societyRepository, transactionTemplate,
                new CommitteeAlerts(adminRepository, notificationService, dispatchLog, transactionTemplate));
    }

    private Bill generateOverdueBill() {
        GenerateBillsRequest req = new GenerateBillsRequest();
        req.setSocietyId(societyId);
        req.setBillingMonth(BillingMonths.earliest());
        req.setConfirmPastDue(true);
        Bill bill = billingService.generateBills(req, adminId).bills().get(0);
        bill.setLateFeeFrom(null); // as if it was made on time, two months ago
        return bill;
    }

    /** Offline-style payment straight into the books: Dr BANK / Cr AR, bill updated. */
    private void pay(Bill bill, long amount) {
        UUID ref = UUID.randomUUID();
        ledgerService.recordEntry(societyId, flatId, "A101", "BANK", "DEBIT", amount, "pay", "PAYMENT", ref, adminId);
        ledgerService.recordEntry(societyId, flatId, "A101", "ACCOUNTS_RECEIVABLE", "CREDIT", amount, "pay", "PAYMENT", ref, adminId);
        bill.setAmountPaidPaise(bill.getAmountPaidPaise() + amount);
        bill.setStatus(bill.getAmountPaidPaise() >= bill.getTotalPaise() ? "PAID" : "PARTIALLY_PAID");
    }

    private long flatReceivable() {
        return ledger.stream().filter(e -> "ACCOUNTS_RECEIVABLE".equals(e.getAccountType()) && flatId.equals(e.getFlatId()))
                .mapToLong(e -> "DEBIT".equals(e.getEntryType()) ? e.getAmountPaise() : -e.getAmountPaise()).sum();
    }

    private long lateFeeCredits(Bill bill) {
        return ledger.stream().filter(e -> "LATE_FEE".equals(e.getAccountType()) && "CREDIT".equals(e.getEntryType())
                && bill.getId().equals(e.getReferenceId())).count();
    }

    private void assertTrialBalanceEqual() {
        TrialBalanceResponse tb = ledgerService.generateTrialBalance(societyId);
        assertEquals(tb.getTotalDebits(), tb.getTotalCredits());
    }

    private void ageEverything(int days) {
        ledger.forEach(e -> e.setCreatedAt(e.getCreatedAt().minusDays(days)));
        waivers.forEach(w -> w.setCreatedAt(w.getCreatedAt().minusDays(days)));
    }

    private Bill billDue(LocalDate due, long paid, String status) {
        Bill b = new Bill();
        b.setSocietyId(societyId);
        b.setFlatId(flatId);
        b.setAptCode("A101");
        b.setBillType("MAINTENANCE");
        b.setBillingMonth(due.withDayOfMonth(1));
        b.setDueDate(due);
        b.setBaseAmountPaise(500_000L);
        b.setTotalPaise(500_000L);
        b.setAmountPaidPaise(paid);
        b.setStatus(status);
        return billRepository.save(b);
    }

    @Test
    void noLateFeeConfigured_billsPastDueStillBecomeOverdue_withoutAnyFee() {
        when(billingConfigRepository.findBySocietyId(societyId)).thenReturn(Optional.empty());
        LocalDate today = AppTime.today();
        Bill dueYesterday = billDue(today.minusDays(1), 0L, "PENDING");
        Bill partPaid = billDue(today.minusDays(5), 100_000L, "PARTIALLY_PAID");
        Bill dueToday = billDue(today, 0L, "PENDING");
        Bill paid = billDue(today.minusDays(5), 500_000L, "PAID");

        scheduler.processLateFees();

        assertEquals("OVERDUE", dueYesterday.getStatus());
        assertEquals("OVERDUE", partPaid.getStatus());
        assertEquals("PENDING", dueToday.getStatus(), "due today is not overdue yet");
        assertEquals("PAID", paid.getStatus());
        assertEquals(0L, dueYesterday.getLateFeePaise());
        assertTrue(ledger.isEmpty(), "no late fee is booked without a config");
    }

    @Test
    void zeroLateFeeConfigured_billsPastDueStillBecomeOverdue() {
        config.setLateFeeValuePaise(0L);
        Bill dueYesterday = billDue(AppTime.today().minusDays(1), 0L, "PENDING");
        scheduler.processLateFees();
        assertEquals("OVERDUE", dueYesterday.getStatus());
        assertTrue(ledger.isEmpty());
    }

    @Test
    void anOverdueBillCanStillBePaidFromCredit() {
        when(billingConfigRepository.findBySocietyId(societyId)).thenReturn(Optional.empty());
        when(paymentRepository.save(any(Payment.class))).thenAnswer(i -> {
            Payment p = i.getArgument(0);
            if (p.getId() == null) p.setId(UUID.randomUUID());
            return p;
        });
        Bill bill = billDue(AppTime.today().minusDays(3), 0L, "PENDING");
        scheduler.processLateFees();
        assertEquals("OVERDUE", bill.getStatus());

        advanceService.recordAdvance(societyId, flatId, "A101", 200_000L, "ADVANCE", UUID.randomUUID(), "cash", adminId);
        advanceService.applyAdvanceToBill(societyId, bill.getId(), adminId);
        assertEquals("PARTIALLY_PAID", bill.getStatus());

        scheduler.processLateFees(); // still past due
        assertEquals("OVERDUE", bill.getStatus());

        advanceService.recordAdvance(societyId, flatId, "A101", 300_000L, "ADVANCE", UUID.randomUUID(), "cash", adminId);
        advanceService.applyAdvanceToBill(societyId, bill.getId(), adminId);
        assertEquals("PAID", bill.getStatus());
        scheduler.processLateFees();
        assertEquals("PAID", bill.getStatus());
        assertTrialBalanceEqual();
    }

    @Test
    void waivedLateFee_notReappliedNextRun_butReappliedAMonthLaterIfUnpaid() {
        Bill bill = generateOverdueBill();
        scheduler.processLateFees();
        assertEquals(1, lateFeeCredits(bill));
        assertEquals(10_000L, bill.getLateFeePaise());

        billingService.waiveLateFee(societyId, bill.getId(), "first time", adminId);
        assertEquals(0L, bill.getLateFeePaise());
        assertTrialBalanceEqual();

        scheduler.processLateFees(); // next run: fee and waiver are both recent
        assertEquals(1, lateFeeCredits(bill));
        assertEquals(0L, bill.getLateFeePaise());

        ageEverything(31); // a month later, still unpaid
        scheduler.processLateFees();
        assertEquals(2, lateFeeCredits(bill));
        assertEquals(10_000L, bill.getLateFeePaise());
        assertEquals(510_000L, bill.getTotalPaise());
        assertTrialBalanceEqual();
    }

    // ---- V4: no late fee while a payment waits for the committee ----

    private static final LocalDate DUE = LocalDate.of(2026, 11, 10);

    @org.junit.jupiter.api.AfterEach
    void realClock() {
        AppTime.useSystemClock();
    }

    /** The nightly run at 02:00 IST on [day]. */
    private void nightOf(LocalDate day, Bill... waiting) {
        nightAt(day.atTime(2, 0).atZone(AppTime.ZONE), waiting);
    }

    private void nightAt(ZonedDateTime at, Bill... waiting) {
        AppTime.useClock(java.time.Clock.fixed(at.toInstant(), AppTime.ZONE));
        waitFor(waiting);
        int before = ledger.size();
        scheduler.processLateFees();
        ledger.subList(before, ledger.size()).forEach(e -> e.setCreatedAt(at)); // entries are stamped with the real clock
    }

    private void waitFor(Bill... waiting) {
        when(paymentRepository.isWaiting(any())).thenAnswer(i -> java.util.Arrays.stream(waiting)
                .anyMatch(b -> b.getId().equals(i.getArgument(0))));
    }

    /** What confirming a submission does to the bill. */
    private void confirm(Bill bill, long amount, LocalDate paidOn) {
        if (lateFeeService.feesRemovedBy(bill, amount, paidOn) > 0) lateFeeService.removeFeesChargedAfter(bill, paidOn, adminId);
        if (amount == bill.outstandingPaise()) lateFeeService.settleSkipped(bill, paidOn);
        pay(bill, amount);
    }

    @Test
    void whileAPaymentWaits_theBillIsOverdueButGetsNoFee_andARejectAddsItOnce() {
        Bill bill = billDue(DUE, 0L, "PENDING");
        Bill other = billDue(DUE, 0L, "PENDING");
        nightOf(DUE.plusDays(1), bill);
        nightOf(DUE.plusDays(2), bill);
        assertEquals("OVERDUE", bill.getStatus());
        assertEquals(0, lateFeeCredits(bill));
        assertEquals(1, lateFeeCredits(other), "only the waiting bill is spared");

        nightOf(DUE.plusDays(3)); // rejected: no longer waiting
        assertEquals(1, lateFeeCredits(bill));
        assertEquals(510_000L, bill.getTotalPaise());
        assertNull(bill.getLateFeeSkippedOn());
        nightOf(DUE.plusDays(4));
        assertEquals(1, lateFeeCredits(bill), "once");
        assertTrialBalanceEqual();
    }

    /** The nights a bill due on [due] is charged in the next [days] nights. The job starts a second earlier each night. */
    private List<LocalDate> chargedOn(LocalDate due, int days) {
        Bill bill = billDue(due, 0L, "PENDING");
        List<LocalDate> charged = new ArrayList<>();
        for (int d = 1; d <= days; d++) {
            LocalDate night = due.plusDays(d);
            int before = ledger.size();
            nightAt(night.atTime(2, 0).atZone(AppTime.ZONE).plusSeconds(days - d));
            if (ledger.size() > before) charged.add(night);
        }
        assertEquals(500_000L + 10_000L * charged.size(), bill.getTotalPaise());
        return charged;
    }

    /** W7: by date. With timestamps, a job that started a second earlier than last month skipped a night. */
    @Test
    void anUnpaidBillIsChargedOnceAMonthOnTheSameDay() {
        assertEquals(List.of(LocalDate.of(2026, 1, 11), LocalDate.of(2026, 2, 11), LocalDate.of(2026, 3, 11), LocalDate.of(2026, 4, 11)),
                chargedOn(LocalDate.of(2026, 1, 10), 95));
    }

    @Test
    void aBillDueLateInTheMonth_isNotChargedAgainOnTheFirst() {
        assertEquals(List.of(LocalDate.of(2026, 10, 29), LocalDate.of(2026, 11, 29), LocalDate.of(2026, 12, 29)),
                chargedOn(LocalDate.of(2026, 10, 28), 70));
    }

    @Test
    void neverTwiceInOneCalendarMonth_evenForBillsDueAtTheEndOfAMonth() {
        for (int day = 27; day <= 31; day++) {
            List<LocalDate> charged = chargedOn(LocalDate.of(2026, 1, day), 300);
            assertEquals(charged.size(), charged.stream().map(d -> d.withDayOfMonth(1)).distinct().count(), "due on the " + day);
        }
    }

    /** However long the committee takes, a reject adds one fee, not one per month. */
    @Test
    void twoMonthsOfWaitingThenAReject_addsOneFee() {
        Bill bill = billDue(DUE, 0L, "PENDING");
        for (int d = 1; d <= 62; d++) nightOf(DUE.plusDays(d), bill);
        nightOf(DUE.plusDays(63));
        nightOf(DUE.plusDays(64));
        assertEquals(1, lateFeeCredits(bill));
    }

    @Test
    void confirmedInFull_paidByTheDueDate_addsNoFee() {
        Bill bill = billDue(DUE, 0L, "PENDING");
        nightOf(DUE.plusDays(1), bill);
        confirm(bill, 500_000L, DUE);
        nightOf(DUE.plusDays(5));
        assertEquals("PAID", bill.getStatus());
        assertEquals(0, lateFeeCredits(bill));
    }

    /** A made-up UTR holds the fee back; the real payment comes later. The fee it dodged is still owed. */
    @Test
    void confirmedInFull_butPaidLate_addsTheFeeThatWasHeldBack() {
        Bill bill = billDue(DUE, 0L, "PENDING");
        nightOf(DUE.plusDays(1), bill);
        confirm(bill, 500_000L, DUE.plusDays(4));
        assertEquals("PARTIALLY_PAID", bill.getStatus());
        assertEquals(510_000L, bill.getTotalPaise());
        nightOf(DUE.plusDays(6));
        assertEquals(1, lateFeeCredits(bill), "not a second time");
        assertTrialBalanceEqual();
    }

    /** The next month's fee fell due after the resident had already paid. */
    @Test
    void confirmedInFull_paidBeforeTheNightTheFeeWasDue_addsNoFee() {
        Bill bill = billDue(DUE, 0L, "PENDING");
        nightOf(DUE.plusDays(1));
        ledger.forEach(e -> e.setCreatedAt(AppTime.now())); // the ledger stamps real time
        assertEquals(1, lateFeeCredits(bill));
        nightOf(DUE.plusDays(33), bill);
        assertNotNull(bill.getLateFeeSkippedOn());
        confirm(bill, 510_000L, DUE.plusDays(28));
        nightOf(DUE.plusDays(40));
        assertEquals("PAID", bill.getStatus());
        assertEquals(1, lateFeeCredits(bill));
    }

    @Test
    void confirmedInPart_addsTheFeeForWhatIsStillUnpaidOnTheNextRun() {
        Bill bill = billDue(DUE, 0L, "PENDING");
        nightOf(DUE.plusDays(1), bill);
        confirm(bill, 200_000L, DUE);
        assertEquals(0, lateFeeCredits(bill));
        nightOf(DUE.plusDays(3));
        assertEquals(1, lateFeeCredits(bill));
        assertEquals(510_000L, bill.getTotalPaise());
    }

    @Test
    void aBillWithAWaitingPaymentCannotBeVoidedOrWaived_andGetsNoCredit() {
        Bill bill = billDue(DUE, 0L, "PENDING");
        nightOf(DUE.plusDays(1));
        assertEquals(10_000L, bill.getLateFeePaise());
        advanceService.recordAdvance(societyId, flatId, "A101", 200_000L, "ADVANCE", UUID.randomUUID(), "cash", adminId);
        waitFor(bill);
        var voided = assertThrows(com.apartmentledger.common.exception.ConflictException.class,
                () -> billingService.voidBill(societyId, bill.getId(), "x", adminId));
        assertTrue(voided.getMessage().contains("waiting for confirmation"));
        var waived = assertThrows(com.apartmentledger.common.exception.ConflictException.class,
                () -> billingService.waiveLateFee(societyId, bill.getId(), "x", adminId));
        assertEquals("Confirm or reject the pending payment first, then waive the fee.", waived.getMessage()); // F4
        assertNull(advanceService.applyAdvanceToBill(societyId, bill.getId(), adminId));
        assertEquals("OVERDUE", bill.getStatus());
        assertEquals(510_000L, bill.getTotalPaise());
        assertEquals(0L, bill.getAmountPaidPaise());
    }

    /** The list was read before the lock: what the locked row says decides. */
    @Test
    void aBillPaidBetweenTheListAndTheLockIsLeftAlone_andOneBadBillDoesNotStopTheRest() {
        Bill paid = billDue(DUE, 500_000L, "PAID");
        Bill broken = billDue(DUE, 0L, "PENDING");
        Bill fine = billDue(DUE, 0L, "PENDING");
        Bill stale = new Bill();
        stale.setId(paid.getId());
        stale.setDueDate(DUE);
        stale.setStatus("PENDING");
        org.mockito.Mockito.doReturn(List.of(stale, broken, fine)).when(billRepository).findBySocietyIdAndStatusIn(any(), any());
        org.mockito.Mockito.doThrow(new IllegalStateException("broken")).when(billRepository).findByIdForUpdate(broken.getId());
        nightOf(DUE.plusDays(1));
        assertEquals("PAID", paid.getStatus());
        assertEquals(0, lateFeeCredits(paid));
        assertEquals(1, lateFeeCredits(fine));
    }

    /** W1: turning late fees on must not charge bills from before. */
    @Test
    void billsDueBeforeTheStartDateGetNoLateFee() {
        config.setLateFeeEffectiveFrom(DUE);
        Bill before = billDue(DUE.minusDays(1), 0L, "PENDING");
        Bill onTheDay = billDue(DUE, 0L, "PENDING");
        nightOf(DUE.plusDays(1));
        assertEquals("OVERDUE", before.getStatus());
        assertEquals(0, lateFeeCredits(before));
        assertEquals(1, lateFeeCredits(onTheDay));
    }

    /** W1: 2.5% is stored as 250 basis points. */
    @Test
    void aPercentageLateFeeIsInBasisPoints() {
        config.setLateFeeType("PERCENTAGE");
        config.setLateFeeValuePaise(250L);
        Bill bill = billDue(DUE, 0L, "PENDING");
        nightOf(DUE.plusDays(1));
        assertEquals(12_500L, bill.getLateFeePaise());
    }

    // ---- L1: the date the resident paid decides ----

    /** Due and paid on the 10th, the UTR entered on the 13th, confirmed on the 15th. The fee of the 11th goes. */
    @Test
    void paidOnTheDueDateButEnteredAfterTheFee_removesTheFee() {
        Bill bill = billDue(DUE, 0L, "PENDING");
        nightOf(DUE.plusDays(1));
        assertEquals(510_000L, bill.getTotalPaise());
        nightOf(DUE.plusDays(4), bill);
        nightOf(DUE.plusDays(5), bill);
        confirm(bill, 500_000L, DUE);
        assertEquals("PAID", bill.getStatus());
        assertEquals(500_000L, bill.getTotalPaise());
        assertEquals(0L, bill.getLateFeePaise());
        assertEquals(1, waivers.size());
        assertEquals(10_000L, waivers.get(0).getWaivedAmountPaise());
        assertEquals("Paid on 10 Nov 2026, before this fee was charged", waivers.get(0).getReason());
        assertEquals(adminId, waivers.get(0).getWaivedBy());
        assertEquals(0L, ledger.stream().filter(e -> "LATE_FEE".equals(e.getAccountType()))
                .mapToLong(e -> "CREDIT".equals(e.getEntryType()) ? e.getAmountPaise() : -e.getAmountPaise()).sum());
        assertTrialBalanceEqual();
    }

    @Test
    void paidAfterTheFeeNight_keepsTheFee() {
        Bill part = billDue(DUE, 0L, "PENDING");
        Bill full = billDue(DUE, 0L, "PENDING");
        nightOf(DUE.plusDays(1));
        confirm(part, 500_000L, DUE.plusDays(1)); // the night of that same day had already charged it
        confirm(full, 510_000L, DUE.plusDays(2));
        assertEquals("PARTIALLY_PAID", part.getStatus());
        assertEquals(10_000L, part.outstandingPaise());
        assertEquals("PAID", full.getStatus());
        assertTrue(waivers.isEmpty());
    }

    /** Two months' fees, paid between them: only the second goes. */
    @Test
    void onlyFeesChargedAfterThePaymentDateAreRemoved() {
        Bill bill = billDue(DUE, 0L, "PENDING");
        nightOf(DUE.plusDays(1));
        nightOf(DUE.plusMonths(1).plusDays(1));
        assertEquals(520_000L, bill.getTotalPaise());
        LocalDate between = DUE.plusDays(20);
        assertEquals(10_000L, lateFeeService.feesChargedAfter(bill, between));
        assertEquals(20_000L, lateFeeService.feesChargedAfter(bill, DUE));
        assertEquals(0L, lateFeeService.feesRemovedBy(bill, 500_000L, between), "does not pay the first fee");
        confirm(bill, 510_000L, between);
        assertEquals("PAID", bill.getStatus());
        assertEquals(10_000L, bill.getLateFeePaise());
        assertTrialBalanceEqual();
    }

    @Test
    void aWaivedFeeIsNotRemovedAgain_norOneOnABillWithAWriteOff() {
        Bill bill = billDue(DUE, 0L, "PENDING");
        nightOf(DUE.plusDays(1));
        billingService.waiveLateFee(societyId, bill.getId(), "goodwill", adminId);
        assertEquals(0L, lateFeeService.feesChargedAfter(bill, DUE));
        waivers.forEach(w -> w.setCreatedAt(AppTime.now()));
        nightOf(DUE.plusMonths(1).plusDays(1));
        assertEquals(10_000L, bill.getLateFeePaise());
        assertEquals(10_000L, lateFeeService.feesChargedAfter(bill, DUE), "the new one, not both");
        bill.setWrittenOffPaise(10_000L);
        assertEquals(0L, lateFeeService.feesChargedAfter(bill, DUE));
    }

    /** 2% on a 5,000 bill with 4,000 paid charges 20, not 100. An earlier fee is not charged on. */
    @Test
    void aPercentageFeeIsOnTheUnpaidPart() {
        config.setLateFeeType("PERCENTAGE");
        config.setLateFeeValuePaise(200L);
        Bill part = billDue(DUE, 400_000L, "PARTIALLY_PAID");
        Bill untouched = billDue(DUE, 0L, "PENDING");
        Bill writtenOff = billDue(DUE, 400_000L, "PARTIALLY_PAID");
        writtenOff.setWrittenOffPaise(100_000L);
        Bill onlyFeeLeft = billDue(DUE, 500_000L, "PARTIALLY_PAID");
        onlyFeeLeft.setLateFeePaise(10_000L);
        onlyFeeLeft.setTotalPaise(510_000L);
        nightOf(DUE.plusDays(1));
        assertEquals(2_000L, part.getLateFeePaise());
        assertEquals(10_000L, untouched.getLateFeePaise());
        assertEquals(0L, writtenOff.getLateFeePaise());
        assertEquals(10_000L, onlyFeeLeft.getLateFeePaise(), "nothing more on a bill that only owes a fee");
        nightOf(DUE.plusMonths(1).plusDays(1));
        assertEquals(20_000L, untouched.getLateFeePaise(), "no fee on a fee");
        assertTrialBalanceEqual();
    }

    @Test
    void aPartPaymentRemovesNothing_andTheNextFeeIsOnTheRest() {
        config.setLateFeeType("PERCENTAGE");
        config.setLateFeeValuePaise(200L);
        Bill bill = billDue(DUE, 0L, "PENDING");
        confirm(bill, 400_000L, DUE);
        nightOf(DUE.plusDays(1));
        assertEquals(2_000L, bill.getLateFeePaise());
        assertEquals(0L, lateFeeService.feesRemovedBy(bill, 50_000L, DUE));
        confirm(bill, 50_000L, DUE);
        assertEquals(2_000L, bill.getLateFeePaise());
        confirm(bill, 50_000L, DUE);
        assertEquals("PAID", bill.getStatus(), "the last part, with the fee gone, pays it all");
    }

    /** The fee held back while a payment waits is worked out before that payment is applied. */
    @Test
    void aHeldBackPercentageFeeIsOnWhatWasUnpaidBeforeThePayment() {
        config.setLateFeeType("PERCENTAGE");
        config.setLateFeeValuePaise(200L);
        Bill bill = billDue(DUE, 400_000L, "PARTIALLY_PAID");
        nightOf(DUE.plusDays(1), bill);
        confirm(bill, 100_000L, DUE.plusDays(3));
        assertEquals(2_000L, bill.getLateFeePaise());
        assertEquals(2_000L, bill.outstandingPaise());
    }

    @Test
    void recentWaiverAlone_blocksLateFee() {
        Bill bill = generateOverdueBill();
        LateFeeWaiver w = new LateFeeWaiver();
        w.setBillId(bill.getId());
        w.setCreatedAt(ZonedDateTime.now().minusDays(5));
        waivers.add(w);

        scheduler.processLateFees();

        assertEquals(0, lateFeeCredits(bill));
    }

    @Test
    void voidPartPaidBill_restoresReceivable_andHoldsPaidAsAdvance() {
        long arBefore = flatReceivable();
        Bill bill = generateOverdueBill();
        pay(bill, 200_000L);
        assertTrialBalanceEqual();

        billingService.voidBill(societyId, bill.getId(), "billed twice", adminId);

        assertEquals(arBefore, flatReceivable());
        assertEquals(200_000L, advanceService.balance(societyId, flatId));
        assertEquals(200_000L, bill.getAmountPaidPaise()); // kept as history
        assertEquals("VOID", bill.getStatus());
        assertTrue(ledger.stream().filter(e -> "BILL_VOID".equals(e.getReferenceType()))
                .allMatch(e -> e.getDescription().contains("billed twice")));
        assertTrialBalanceEqual();
        assertTrue(ledgerService.getBalanceSheet(societyId).balanced());
    }

    @Test
    void voidPaidBill_stillBlocked() {
        Bill bill = generateOverdueBill();
        pay(bill, 500_000L);

        assertThrows(com.apartmentledger.common.exception.BadRequestException.class,
                () -> billingService.voidBill(societyId, bill.getId(), "x", adminId));
        assertEquals(0L, advanceService.balance(societyId, flatId));
    }

    @Test
    void waiveLateFeeOnPaidBill_holdsWaivedAmountAsAdvance() {
        Bill bill = generateOverdueBill();
        scheduler.processLateFees();
        pay(bill, 510_000L);
        assertEquals("PAID", bill.getStatus());

        billingService.waiveLateFee(societyId, bill.getId(), "goodwill", adminId);

        assertEquals(10_000L, advanceService.balance(societyId, flatId));
        assertEquals("PAID", bill.getStatus());
        assertEquals(500_000L, bill.getTotalPaise());
        assertEquals(0L, flatReceivable());
        assertTrialBalanceEqual();
        assertTrue(ledgerService.getBalanceSheet(societyId).balanced());
    }

    @Test
    void waiveLateFeeOnUnpaidBill_createsNoAdvance() {
        Bill bill = generateOverdueBill();
        scheduler.processLateFees();

        billingService.waiveLateFee(societyId, bill.getId(), "goodwill", adminId);

        assertEquals(0L, advanceService.balance(societyId, flatId));
        assertTrialBalanceEqual();
    }

    @Test
    void billingMonthMidMonthAndFirst_produceOneBill() {
        GenerateBillsRequest mid = new GenerateBillsRequest();
        mid.setSocietyId(societyId);
        mid.setBillingMonth(BillingMonths.latest().plusDays(14));
        GenerateBillsRequest first = new GenerateBillsRequest();
        first.setSocietyId(societyId);
        first.setBillingMonth(BillingMonths.latest());

        assertEquals(1, billingService.generateBills(mid, adminId).created());
        var second = billingService.generateBills(first, adminId);

        assertEquals(0, second.created());
        assertEquals(1, second.skippedExisting());
        assertTrue(second.bills().isEmpty(), "bills holds only what was made now");
        assertEquals(flatId, second.skipped().get(0).flatId());
        assertEquals(1, bills.size());
        assertEquals(BillingMonths.latest(), bills.values().iterator().next().getBillingMonth());
    }
}
