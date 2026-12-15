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
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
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

    @Mock private PaymentRepository paymentRepository;
    @Mock private BillRepository billRepository;
    @Mock private ResidentRepository residentRepository;
    @Mock private AdminRepository adminRepository;
    @Mock private PaymentDetailsService paymentDetailsService;
    @Mock private PaymentService paymentService;
    @Mock private NotificationService notificationService;
    @InjectMocks private SubmittedPaymentService service;

    private final UUID societyId = UUID.randomUUID();
    private final UUID flatId = UUID.randomUUID();
    private final UUID residentId = UUID.randomUUID();
    private final UUID reviewer = UUID.randomUUID();
    private final LocalDate today = AppTime.today();
    private Bill bill;

    @BeforeEach
    void setUp() {
        bill = new Bill();
        bill.setId(UUID.randomUUID());
        bill.setSocietyId(societyId);
        bill.setFlatId(flatId);
        bill.setAptCode("ZAA001");
        bill.setBillingMonth(today.withDayOfMonth(1));
        bill.setTotalPaise(300_000L);
        bill.setStatus("PENDING");
        when(billRepository.findByIdForUpdate(bill.getId())).thenReturn(Optional.of(bill));
        when(paymentDetailsService.canReceivePayments(societyId)).thenReturn(true);
        when(paymentRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(paymentRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private SubmitPaymentRequest request(Long paise, String method, String utr, LocalDate date, String note) {
        return new SubmitPaymentRequest(bill.getId(), paise, method, utr, date, note);
    }

    private Payment submit(SubmitPaymentRequest r) {
        return service.submit(societyId, flatId, residentId, r);
    }

    private BadRequestException rejected(SubmitPaymentRequest r) {
        BadRequestException e = assertThrows(BadRequestException.class, () -> submit(r));
        verify(paymentRepository, never()).saveAndFlush(any());
        return e;
    }

    @Test
    void aSubmissionWaitsWithoutTouchingTheBillAndTellsTheCommittee() {
        Admin admin = new Admin();
        admin.setId(UUID.randomUUID());
        when(adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(
                societyId, "ACTIVE", List.of("SUPER_ADMIN", "ADMIN", "ACCOUNTANT"))).thenReturn(List.of(admin));

        Payment p = submit(request(120_050L, "UPI", " 4123 abcd 9012 ", today, " June dues "));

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
        verify(paymentRepository, never()).saveAndFlush(any());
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
        assertEquals(150_000L, submit(request(150_000L, "UPI", "412345678901", today, null)).getAmountPaise());
    }

    @Test
    void theDateMustBeWithinTheBillsPeriod() {
        LocalDate earliest = bill.getBillingMonth().minusDays(31);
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

    private Payment waiting(long paise) {
        Payment p = new Payment();
        p.setId(UUID.randomUUID());
        p.setSocietyId(societyId);
        p.setBillId(bill.getId());
        p.setFlatId(flatId);
        p.setAmountPaise(paise);
        p.setReferenceId("412345678901");
        p.setStatus("SUBMITTED");
        p.setSubmittedBy(residentId);
        when(paymentRepository.findByIdForUpdate(p.getId())).thenReturn(Optional.of(p));
        return p;
    }

    @Test
    void confirmAppliesThePaymentAsAnOfflineOne() {
        Payment p = waiting(100_000L);
        service.confirm(societyId, p.getId(), reviewer);
        assertEquals("CONFIRMED", p.getStatus());
        assertEquals(reviewer, p.getReviewedBy());
        assertEquals(reviewer, p.getRecordedBy());
        verify(paymentService).applyOfflinePayment(bill, p, reviewer);
    }

    @Test
    void confirmReChecksTheBill() {
        Payment p = waiting(100_000L);
        bill.setAmountPaidPaise(200_001L);
        assertThrows(BadRequestException.class, () -> service.confirm(societyId, p.getId(), reviewer));
        bill.setStatus("PAID");
        assertThrows(BadRequestException.class, () -> service.confirm(societyId, p.getId(), reviewer));
        assertEquals("SUBMITTED", p.getStatus());
        verifyNoInteractions(paymentService);
    }

    @Test
    void aPaymentSomeoneElseHandledIsAConflict() {
        Payment p = waiting(100_000L);
        p.setStatus("CONFIRMED");
        assertThrows(ConflictException.class, () -> service.confirm(societyId, p.getId(), reviewer));
        assertThrows(ConflictException.class, () -> service.reject(societyId, p.getId(), "no", reviewer));
    }

    @Test
    void anotherSocietysPaymentIsNotFound() {
        Payment p = waiting(100_000L);
        assertThrows(ResourceNotFoundException.class, () -> service.confirm(UUID.randomUUID(), p.getId(), reviewer));
        assertThrows(ResourceNotFoundException.class, () -> service.reject(UUID.randomUUID(), p.getId(), "no", reviewer));
    }

    @Test
    void rejectKeepsTheNoteAndTellsTheResident() {
        Payment p = waiting(100_000L);
        Resident resident = new Resident();
        resident.setId(residentId);
        resident.setStatus("ACTIVE");
        resident.setEmail("r@x.test");
        when(residentRepository.findById(residentId)).thenReturn(Optional.of(resident));

        service.reject(societyId, p.getId(), " Not in the bank statement ", reviewer);

        assertEquals("FAILED", p.getStatus());
        assertEquals("Not in the bank statement", p.getReviewNote());
        assertEquals(reviewer, p.getReviewedBy());
        verifyNoInteractions(paymentService);
        verify(notificationService).sendNotification(eq(societyId), eq(residentId), eq("RESIDENT"), eq("PAYMENT_REJECTED"),
                any(), contains("Not in the bank statement"), any(), eq("r@x.test"));
    }

    @Test
    void rejectNeedsANoteOfAtMost500Characters() {
        Payment p = waiting(100_000L);
        for (String bad : new String[] {null, " ", "x".repeat(501)}) {
            assertThrows(BadRequestException.class, () -> service.reject(societyId, p.getId(), bad, reviewer));
        }
        assertEquals("SUBMITTED", p.getStatus());
    }
}
