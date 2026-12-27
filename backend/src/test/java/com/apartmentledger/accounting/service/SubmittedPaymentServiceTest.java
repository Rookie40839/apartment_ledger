package com.apartmentledger.accounting.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.apartmentledger.accounting.dto.SubmitPaymentRequest;
import com.apartmentledger.accounting.dto.SubmitPaymentRequest.Allocation;
import com.apartmentledger.accounting.dto.SubmittedPaymentDto;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.entity.PaymentSubmission;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.accounting.repository.PaymentSubmissionRepository;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ConflictException;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.operations.service.NotificationService;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/** B2: every rule on a resident's UTR submission, and confirm and reject. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SubmittedPaymentServiceTest {

    @Mock private PaymentSubmissionRepository submissionRepository;
    @Mock private LateFeeService lateFeeService;
    @Mock private PaymentRepository paymentRepository;
    @Mock private BillRepository billRepository;
    @Mock private ResidentRepository residentRepository;
    @Mock private AdminRepository adminRepository;
    @Mock private PaymentDetailsService paymentDetailsService;
    @Mock private PaymentService paymentService;
    @Mock private NotificationService notificationService;
    @Mock private AdvanceService advanceService;
    @InjectMocks private SubmittedPaymentService service;

    private final UUID societyId = UUID.randomUUID();
    private final UUID flatId = UUID.randomUUID();
    private final UUID residentId = UUID.randomUUID();
    private final UUID reviewer = UUID.randomUUID();
    private final LocalDate today = AppTime.today();
    private Bill bill;

    @BeforeEach
    void setUp() {
        bill = newBill(today.withDayOfMonth(1));
        when(paymentDetailsService.canReceivePayments(societyId)).thenReturn(true);
        when(submissionRepository.saveAndFlush(any())).thenAnswer(i -> {
            PaymentSubmission s = i.getArgument(0);
            s.setId(UUID.randomUUID());
            return s;
        });
        when(paymentRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private Bill newBill(LocalDate month) {
        Bill b = new Bill();
        b.setId(UUID.randomUUID());
        b.setSocietyId(societyId);
        b.setFlatId(flatId);
        b.setAptCode("ZAA001");
        b.setBillingMonth(month);
        b.setTotalPaise(300_000L);
        b.setStatus("PENDING");
        when(billRepository.findByIdForUpdate(b.getId())).thenReturn(Optional.of(b));
        return b;
    }

    private SubmitPaymentRequest split(Allocation... allocations) {
        return new SubmitPaymentRequest(null, null, "UPI", "412345678901", today, null, List.of(allocations));
    }

    private List<Payment> savedPayments(int count) {
        org.mockito.ArgumentCaptor<Payment> saved = org.mockito.ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository, org.mockito.Mockito.times(count)).save(saved.capture());
        return saved.getAllValues();
    }

    private SubmitPaymentRequest request(Long paise, String method, String utr, LocalDate date, String note) {
        return new SubmitPaymentRequest(bill.getId(), paise, method, utr, date, note, null);
    }

    private SubmittedPaymentDto submit(SubmitPaymentRequest r) {
        return service.submit(societyId, flatId, residentId, r);
    }

    private BadRequestException rejected(SubmitPaymentRequest r) {
        BadRequestException e = assertThrows(BadRequestException.class, () -> submit(r));
        verify(submissionRepository, never()).saveAndFlush(any());
        verify(paymentRepository, never()).save(any());
        return e;
    }

    @Test
    void aSubmissionWaitsWithoutTouchingTheBillAndTellsTheCommittee() {
        Admin admin = new Admin();
        admin.setId(UUID.randomUUID());
        when(adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(
                societyId, "ACTIVE", List.of("SUPER_ADMIN", "ADMIN", "ACCOUNTANT"))).thenReturn(List.of(admin));

        SubmittedPaymentDto sent = submit(request(120_050L, "UPI", " 4123 abcd 9012 ", today, " June dues "));

        Payment p = savedPayments(1).get(0);
        assertEquals(sent.id(), p.getSubmissionId());
        assertEquals(bill.getId(), sent.billId());
        assertEquals("SUBMITTED", sent.status());
        assertEquals(120_050L, sent.amountPaise());
        assertEquals("SUBMITTED", p.getStatus());
        assertEquals("4123 abcd 9012", p.getReferenceId(), "kept as typed");
        assertEquals("4123ABCD9012", p.getUtrNormalized());
        assertEquals("June dues", p.getNotes());
        assertEquals(residentId, p.getSubmittedBy());
        assertNull(p.getRecordedBy());
        assertEquals(0L, bill.getAmountPaidPaise());
        assertEquals("PENDING", bill.getStatus());
        verifyNoInteractions(paymentService);
        verify(notificationService).sendNotification(eq(societyId), eq(admin.getId()), eq("ADMIN"), eq("PAYMENT_SUBMITTED"),
                any(), contains("Rs. 1200.50"), any(), isNull());
    }

    @Test
    void anotherFlatsBillIsForbidden() {
        assertThrows(ForbiddenException.class,
                () -> service.submit(societyId, UUID.randomUUID(), residentId, request(100L, "UPI", "412345678901", today, null)));
        verify(submissionRepository, never()).saveAndFlush(any());
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void aSocietyWithoutPaymentDetailsCannotTakeSubmissions() {
        when(paymentDetailsService.canReceivePayments(societyId)).thenReturn(false);
        assertTrue(rejected(request(100L, "UPI", "412345678901", today, null)).getMessage().contains("payment details"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PAID", "VOID", "CANCELLED"})
    void aBillThatIsNotPayableIsRefused(String status) {
        bill.setStatus(status);
        rejected(request(100L, "UPI", "412345678901", today, null));
    }

    @Test
    void theAmountMustFitWhatIsOwedLessPendingSubmissions() {
        bill.setAmountPaidPaise(50_000L);
        when(paymentRepository.sumAmountByBillIdAndStatus(bill.getId(), "SUBMITTED")).thenReturn(100_000L);
        for (Long bad : new Long[] {null, 0L, -1L, 150_001L}) {
            rejected(request(bad, "UPI", "412345678901", today, null));
        }
        assertEquals(150_000L, submit(request(150_000L, "UPI", "412345678901", today, null)).amountPaise());
    }

    @Test
    void theDateMustBeWithinTheBillsPeriod() {
        LocalDate earliest = bill.getBillingMonth().minusDays(180);
        rejected(request(100L, "UPI", "412345678901", null, null));
        rejected(request(100L, "UPI", "412345678901", today.plusDays(1), null));
        rejected(request(100L, "UPI", "412345678901", earliest.minusDays(1), null));
        submit(request(100L, "UPI", "412345678901", earliest, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "12345", "1234-5678-90", "1234567890123456789012345678901"})
    void theUtrMustBe6To30LettersAndDigits(String utr) {
        rejected(request(100L, "UPI", utr, today, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CASH", "ONLINE", "ADVANCE", "upi"})
    void onlyBankMethodsAreAccepted(String method) {
        rejected(request(100L, method, "412345678901", today, null));
    }

    @Test
    void aLongNoteIsRefused() {
        rejected(request(100L, "UPI", "412345678901", today, "x".repeat(501)));
    }

    @Test
    void aUsedUtrIsAConflict() {
        when(paymentRepository.utrAlreadyUsed(societyId, "412345678901")).thenReturn(true);
        ConflictException e = assertThrows(ConflictException.class,
                () -> submit(request(100L, "UPI", "4123 4567 8901", today, null)));
        assertEquals("This UTR was already submitted", e.getMessage());
    }

    @Test
    void aBillTakesAtMostThreePendingSubmissions() {
        when(paymentRepository.countByBillIdAndStatus(bill.getId(), "SUBMITTED")).thenReturn(3L);
        rejected(request(100L, "UPI", "412345678901", today, null));
    }

    // ---- one transfer, several bills ----

    @Test
    void oneTransferPaysSeveralBills() {
        Bill older = newBill(today.withDayOfMonth(1).minusMonths(1));
        SubmittedPaymentDto sent = submit(split(new Allocation(bill.getId(), 300_000L), new Allocation(older.getId(), 50_000L)));

        assertEquals(350_000L, sent.amountPaise());
        assertEquals(List.of(older.getId(), bill.getId()),
                sent.allocations().stream().map(SubmittedPaymentDto.BillShare::billId).toList(), "oldest month first");
        List<Payment> parts = savedPayments(2);
        assertTrue(parts.stream().allMatch(p -> sent.id().equals(p.getSubmissionId()) && "412345678901".equals(p.getUtrNormalized())));
        assertEquals(350_000L, parts.stream().mapToLong(Payment::getAmountPaise).sum());
    }

    @Test
    void aSplitIsRefusedAsAWhole() {
        Bill other = newBill(today.withDayOfMonth(1));
        Allocation fine = new Allocation(bill.getId(), 100L);
        rejected(split());
        rejected(split(fine, fine));
        rejected(split(fine, new Allocation(null, 100L)));
        rejected(split(fine, new Allocation(other.getId(), null)));
        assertTrue(rejected(split(fine, new Allocation(other.getId(), 300_001L))).getMessage().contains("bill of ZAA001"));
        other.setStatus("PAID");
        rejected(split(fine, new Allocation(other.getId(), 100L)));
        other.setStatus("PENDING");
        other.setFlatId(UUID.randomUUID());
        assertThrows(ForbiddenException.class, () -> submit(split(fine, new Allocation(other.getId(), 100L))));
        Allocation[] thirteen = java.util.stream.IntStream.range(0, 13)
                .mapToObj(i -> new Allocation(newBill(today.withDayOfMonth(1)).getId(), 100L)).toArray(Allocation[]::new);
        rejected(split(thirteen));
        submit(split(java.util.Arrays.copyOf(thirteen, 12)));
    }

    /** The bill month the date is too early for decides, not only the first one. */
    @Test
    void theDateIsCheckedForEveryBill() {
        Bill later = newBill(today.withDayOfMonth(1).plusMonths(8)); // more than 180 days away
        rejected(split(new Allocation(bill.getId(), 100L), new Allocation(later.getId(), 100L)));
    }

    // ---- confirm and reject ----

    private PaymentSubmission waiting(long paise, Bill... more) {
        PaymentSubmission s = new PaymentSubmission();
        s.setId(UUID.randomUUID());
        s.setSocietyId(societyId);
        s.setFlatId(flatId);
        s.setUtr("412345678901");
        s.setStatus("SUBMITTED");
        s.setSubmittedBy(residentId);
        List<Payment> parts = new java.util.ArrayList<>();
        for (Bill b : java.util.stream.Stream.concat(java.util.stream.Stream.of(bill), java.util.Arrays.stream(more)).toList()) {
            Payment p = new Payment();
            p.setId(UUID.randomUUID());
            p.setSubmissionId(s.getId());
            p.setSocietyId(societyId);
            p.setBillId(b.getId());
            p.setAmountPaise(paise);
            p.setStatus("SUBMITTED");
            parts.add(p);
        }
        s.setTotalPaise(paise * parts.size());
        when(submissionRepository.findByIdForUpdate(s.getId())).thenReturn(Optional.of(s));
        when(paymentRepository.findBySubmissionIdIn(List.of(s.getId()))).thenReturn(parts);
        return s;
    }

    private List<Payment> partsOf(PaymentSubmission s) {
        return paymentRepository.findBySubmissionIdIn(List.of(s.getId()));
    }

    @Test
    void confirmAppliesEachPartAsAnOfflinePayment() {
        Bill second = newBill(today.withDayOfMonth(1));
        PaymentSubmission s = waiting(100_000L, second);
        service.confirm(societyId, s.getId(), reviewer, null, null, null);
        assertEquals("CONFIRMED", s.getStatus());
        assertEquals(reviewer, s.getReviewedBy());
        for (Payment p : partsOf(s)) {
            assertEquals("CONFIRMED", p.getStatus());
            assertEquals(reviewer, p.getReviewedBy());
            assertEquals(reviewer, p.getRecordedBy());
        }
        verify(paymentService).applyOfflinePayment(bill, partsOf(s).get(0), reviewer);
        verify(paymentService).applyOfflinePayment(second, partsOf(s).get(1), reviewer);
    }

    /** Opposite orders of the same two bills must lock them the same way round, or two requests deadlock. */
    @Test
    void billsAreLockedInIdOrder() {
        Bill second = newBill(today.withDayOfMonth(1));
        List<UUID> ids = java.util.stream.Stream.of(bill.getId(), second.getId()).sorted().toList();
        submit(split(new Allocation(ids.get(1), 100L), new Allocation(ids.get(0), 100L)));
        service.confirm(societyId, waiting(100L, second).getId(), reviewer, null, null, null);
        org.mockito.ArgumentCaptor<UUID> locked = org.mockito.ArgumentCaptor.forClass(UUID.class);
        verify(billRepository, org.mockito.Mockito.times(4)).findByIdForUpdate(locked.capture());
        assertEquals(List.of(ids.get(0), ids.get(1), ids.get(0), ids.get(1)), locked.getAllValues());
    }

    /**
     * L2: a bill that owes less than its part now (another payment, a waiver) takes what it owes and the rest
     * becomes credit; nothing is confirmed until the confirmer has seen that credit.
     */
    @Test
    void aPartLargerThanTheBillNowOwesPaysTheBillAndTheRestBecomesCredit() {
        Bill second = newBill(today.withDayOfMonth(1).minusMonths(1));
        PaymentSubmission s = waiting(100_000L, second);
        second.setAmountPaidPaise(200_001L); // owes 99,999

        assertThrows(ConflictException.class, () -> service.confirm(societyId, s.getId(), reviewer, null, null, null));
        assertThrows(ConflictException.class, () -> service.confirm(societyId, s.getId(), reviewer, null, 2L, null));
        assertEquals("SUBMITTED", s.getStatus());
        verifyNoInteractions(paymentService, advanceService);

        service.confirm(societyId, s.getId(), reviewer, null, 1L, null);

        Payment secondPart = partsOf(s).stream().filter(p -> p.getBillId().equals(second.getId())).findFirst().orElseThrow();
        assertEquals(99_999L, secondPart.getAmountPaise(), "the payment row is what reached the bill");
        verify(paymentService).applyOfflinePayment(second, secondPart, reviewer);
        verify(advanceService).recordAdvance(eq(societyId), any(), any(), eq(1L), eq("PAYMENT_SUBMISSION"), eq(s.getId()),
                eq("Extra from UTR 412345678901"), eq(reviewer));
        verify(advanceService).applyToOpenBills(eq(societyId), any(), eq(reviewer));
    }

    /** L2: a bill paid meanwhile takes nothing; its part becomes credit whole and is marked CREDITED. */
    @Test
    void aPartForABillPaidMeanwhileBecomesCreditWhole() {
        Bill second = newBill(today.withDayOfMonth(1).minusMonths(1));
        PaymentSubmission s = waiting(100_000L, second);
        second.setStatus("PAID");
        second.setAmountPaidPaise(300_000L);

        service.confirm(societyId, s.getId(), reviewer, null, 100_000L, null);

        Payment secondPart = partsOf(s).stream().filter(p -> p.getBillId().equals(second.getId())).findFirst().orElseThrow();
        assertEquals("CREDITED", secondPart.getStatus());
        verify(paymentService, never()).applyOfflinePayment(eq(second), any(), any());
        verify(paymentService).applyOfflinePayment(eq(bill), any(), eq(reviewer));
        verify(advanceService).recordAdvance(eq(societyId), any(), any(), eq(100_000L), eq("PAYMENT_SUBMISSION"),
                eq(s.getId()), any(), eq(reviewer));
    }

    /** A written-off bill still refuses, as before L2. */
    @Test
    void aWrittenOffBillStillRefusesAndNothingIsApplied() {
        Bill second = newBill(today.withDayOfMonth(1).minusMonths(1));
        PaymentSubmission s = waiting(100_000L, second);
        second.setStatus("WRITTEN_OFF");
        String month = java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.ENGLISH).format(second.getBillingMonth());
        BadRequestException e = assertThrows(BadRequestException.class, () -> service.confirm(societyId, s.getId(), reviewer, null, null, null));
        assertTrue(e.getMessage().contains(month), e.getMessage());
        assertEquals("SUBMITTED", s.getStatus());
        assertTrue(partsOf(s).stream().allMatch(p -> "SUBMITTED".equals(p.getStatus())));
        verifyNoInteractions(paymentService, advanceService);
    }

    /** L2: an extra on top of the parts; refused when negative; old apps that send none give 0. */
    @Test
    void anExtraIsAddedToTheTotalAndKeptOnTheSubmission() {
        SubmittedPaymentDto sent = submit(new SubmitPaymentRequest(null, null, "UPI", "412345678901", today, null,
                List.of(new Allocation(bill.getId(), 100_000L)), 50_000L));
        assertEquals(150_000L, sent.amountPaise());
        assertEquals(50_000L, sent.extraPaise());
        assertEquals(100_000L, savedPayments(1).get(0).getAmountPaise(), "the extra is on no bill");

        assertTrue(rejectedExtra(-1L).getMessage().contains("cannot be negative"));
        assertEquals(0L, submit(request(100L, "UPI", "512345678901", today, null)).extraPaise());
    }

    private BadRequestException rejectedExtra(long extra) {
        return assertThrows(BadRequestException.class, () -> submit(new SubmitPaymentRequest(null, null, "UPI",
                "612345678901", today, null, List.of(new Allocation(bill.getId(), 100L)), extra)));
    }

    @Test
    void aPaymentSomeoneElseHandledIsAConflict() {
        PaymentSubmission s = waiting(100_000L);
        s.setStatus("CONFIRMED");
        assertThrows(ConflictException.class, () -> service.confirm(societyId, s.getId(), reviewer, null, null, null));
        assertThrows(ConflictException.class, () -> service.reject(societyId, s.getId(), "no", reviewer));
    }

    @Test
    void anotherSocietysPaymentIsNotFound() {
        PaymentSubmission s = waiting(100_000L);
        assertThrows(ResourceNotFoundException.class, () -> service.confirm(UUID.randomUUID(), s.getId(), reviewer, null, null, null));
        assertThrows(ResourceNotFoundException.class, () -> service.reject(UUID.randomUUID(), s.getId(), "no", reviewer));
    }

    /** App builds from before split payments send the payment's id. */
    @Test
    void aPaymentIdNamesItsSubmission() {
        PaymentSubmission s = waiting(100_000L);
        Payment p = partsOf(s).get(0);
        when(submissionRepository.findById(s.getId())).thenReturn(Optional.of(s));
        when(paymentRepository.findById(p.getId())).thenReturn(Optional.of(p));
        assertEquals(Optional.of(s.getId()), service.submissionId(societyId, s.getId()));
        assertEquals(Optional.of(s.getId()), service.submissionId(societyId, p.getId()));
        assertEquals(Optional.empty(), service.submissionId(UUID.randomUUID(), p.getId()));
        p.setSubmissionId(null);
        assertEquals(Optional.empty(), service.submissionId(societyId, p.getId()), "a flagged offline payment");
    }

    @Test
    void rejectKeepsTheNoteAndTellsTheResidentOnce() {
        PaymentSubmission s = waiting(100_000L, newBill(today.withDayOfMonth(1)));
        Resident resident = new Resident();
        resident.setId(residentId);
        resident.setStatus("ACTIVE");
        resident.setEmail("r@x.test");
        when(residentRepository.findById(residentId)).thenReturn(Optional.of(resident));

        service.reject(societyId, s.getId(), " Not in the bank statement ", reviewer);

        assertEquals("FAILED", s.getStatus());
        assertEquals("Not in the bank statement", s.getReviewNote());
        for (Payment p : partsOf(s)) {
            assertEquals("FAILED", p.getStatus());
            assertEquals("Not in the bank statement", p.getReviewNote());
            assertEquals(reviewer, p.getReviewedBy());
        }
        verifyNoInteractions(paymentService);
        verify(notificationService).sendNotification(eq(societyId), eq(residentId), eq("RESIDENT"), eq("PAYMENT_REJECTED"),
                any(), contains("Not in the bank statement"), eq("/resident/dues"), eq("r@x.test"));
    }

    @Test
    void rejectNeedsANoteOfAtMost500Characters() {
        PaymentSubmission s = waiting(100_000L);
        for (String bad : new String[] {null, " ", "x".repeat(501)}) {
            assertThrows(BadRequestException.class, () -> service.reject(societyId, s.getId(), bad, reviewer));
        }
        assertEquals("SUBMITTED", s.getStatus());
    }
}
