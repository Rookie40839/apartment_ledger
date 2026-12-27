package com.apartmentledger.accounting.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.apartmentledger.accounting.dto.RecordPaymentRequest;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.event.PaymentReceivedEvent;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.accounting.repository.PaymentOrderRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ConflictException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.operations.service.NotificationService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FlaggedPaymentReviewTest {

    @Mock PaymentRepository paymentRepository;
    @Mock private com.apartmentledger.accounting.repository.PaymentSubmissionRepository submissionRepository;
    @Mock PaymentOrderRepository paymentOrderRepository;
    @Mock BillRepository billRepository;
    @Mock ResidentRepository residentRepository;
    @Mock LedgerEntryRepository ledgerEntryRepository;
    @Mock ApplicationEventPublisher eventPublisher;
    @Mock NotificationService notificationService;
    @Mock AdminRepository adminRepository;

    final List<LedgerEntry> ledger = new ArrayList<>();
    final Map<UUID, Payment> payments = new HashMap<>();
    final Map<UUID, Bill> bills = new HashMap<>();
    PaymentService service;

    final UUID societyId = UUID.randomUUID();
    final UUID otherSociety = UUID.randomUUID();
    final UUID flatId = UUID.randomUUID();
    final UUID reviewer = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        AdvanceServiceTest.FakeLedger.wire(ledgerEntryRepository, ledger);
        when(paymentRepository.save(any(Payment.class))).thenAnswer(i -> {
            Payment p = i.getArgument(0);
            if (p.getId() == null) p.setId(UUID.randomUUID());
            payments.put(p.getId(), p);
            return p;
        });
        when(paymentRepository.findByIdForUpdate(any())).thenAnswer(i -> Optional.ofNullable(payments.get(i.getArgument(0))));
        when(paymentRepository.findBySocietyIdAndStatusOrderByCreatedAtDesc(any(), any())).thenAnswer(i -> payments.values().stream()
                .filter(p -> p.getSocietyId().equals(i.getArgument(0)) && p.getStatus().equals(i.getArgument(1)))
                .toList());
        when(billRepository.findByIdForUpdate(any())).thenAnswer(i -> Optional.ofNullable(bills.get(i.getArgument(0))));
        when(billRepository.save(any(Bill.class))).thenAnswer(i -> i.getArgument(0));
        Resident resident = new Resident();
        resident.setId(UUID.randomUUID());
        resident.setEmail("r@x.com");
        when(residentRepository.findByFlatIdAndStatus(flatId, "ACTIVE")).thenReturn(List.of(resident));

        LedgerService ledgerService = new LedgerService(ledgerEntryRepository);
        AdvanceService advanceService = new AdvanceService(ledgerService, ledgerEntryRepository, billRepository, paymentRepository,
                AdvanceServiceTest.FakeLedger.flats(societyId));
        service = new PaymentService(paymentRepository, submissionRepository, paymentOrderRepository, billRepository, ledgerService,
                org.mockito.Mockito.mock(com.apartmentledger.accounting.service.LateFeeService.class),
                residentRepository, eventPublisher, advanceService, notificationService, adminRepository);
    }

    private Bill bill(UUID society, long total, long paid, String status) {
        Bill b = new Bill();
        b.setId(UUID.randomUUID());
        b.setSocietyId(society);
        b.setFlatId(flatId);
        b.setAptCode("A-101");
        b.setTotalPaise(total);
        b.setAmountPaidPaise(paid);
        b.setStatus(status);
        b.setBillingMonth(java.time.LocalDate.now().withDayOfMonth(1));
        bills.put(b.getId(), b);
        return b;
    }

    private Payment flagged(Bill bill, long amount) {
        Payment p = new Payment();
        p.setId(UUID.randomUUID());
        p.setSocietyId(bill.getSocietyId());
        p.setBillId(bill.getId());
        p.setFlatId(bill.getFlatId());
        p.setAptCode(bill.getAptCode());
        p.setAmountPaise(amount);
        p.setPaymentMethod("CASH");
        p.setPaymentDate(LocalDate.now());
        p.setStatus("FLAGGED");
        p.setNotes("[FLAGGED as possible duplicate]");
        payments.put(p.getId(), p);
        return p;
    }

    @Test
    void aSecondIdenticalOfflinePaymentIsFlaggedAndTouchesNothing() {
        Bill b = bill(societyId, 500_000L, 0L, "PENDING");
        when(paymentRepository.existsByBillIdAndAmountPaiseAndStatusInAndCreatedAtAfter(
                any(), any(), eq(List.of("CONFIRMED", "FLAGGED", "SUBMITTED")), any())).thenReturn(true);
        RecordPaymentRequest r = new RecordPaymentRequest();
        r.setSocietyId(societyId);
        r.setBillId(b.getId());
        r.setAmountPaise(100_000L);
        r.setPaymentMethod("CASH");
        r.setPaymentDate(LocalDate.now());

        Payment p = service.recordOfflinePayment(r, reviewer);

        assertEquals("FLAGGED", p.getStatus());
        assertEquals(0L, b.getAmountPaidPaise());
        assertTrue(ledger.isEmpty());
    }

    @Test
    void listShowsOnlyThisSocietysFlaggedPayments() {
        Payment mine = flagged(bill(societyId, 500_000L, 0L, "PENDING"), 100_000L);
        flagged(bill(otherSociety, 500_000L, 0L, "PENDING"), 100_000L);
        Payment confirmed = flagged(bill(societyId, 500_000L, 0L, "PENDING"), 100_000L);
        confirmed.setStatus("CONFIRMED");

        assertEquals(List.of(mine), service.listFlagged(societyId));
    }

    @Test
    void confirmAppliesItLikeANormalOfflinePayment() {
        Bill b = bill(societyId, 500_000L, 100_000L, "PARTIALLY_PAID");
        Payment p = flagged(b, 150_000L);

        Payment result = service.confirmFlagged(societyId, p.getId(), reviewer, null);

        assertEquals("CONFIRMED", result.getStatus());
        assertEquals(250_000L, b.getAmountPaidPaise());
        assertEquals("PARTIALLY_PAID", b.getStatus());
        assertEquals(2, ledger.size());
        assertEquals("BANK", ledger.get(0).getAccountType());
        assertEquals("DEBIT", ledger.get(0).getEntryType());
        assertEquals("ACCOUNTS_RECEIVABLE", ledger.get(1).getAccountType());
        assertEquals("CREDIT", ledger.get(1).getEntryType());
        assertEquals(flatId, ledger.get(1).getFlatId());
        assertEquals(p.getId(), ledger.get(1).getReferenceId());
        verify(eventPublisher).publishEvent(any(PaymentReceivedEvent.class));
    }

    @Test
    void confirmThatClearsTheBillMarksItPaid() {
        Bill b = bill(societyId, 500_000L, 400_000L, "PARTIALLY_PAID");
        service.confirmFlagged(societyId, flagged(b, 100_000L).getId(), reviewer, null);
        assertEquals("PAID", b.getStatus());
    }

    @Test
    void confirmMoreThanTheBillStillOwesIs400AndChangesNothing() {
        Bill b = bill(societyId, 500_000L, 450_000L, "PARTIALLY_PAID");
        Payment p = flagged(b, 100_000L);

        assertThrows(BadRequestException.class, () -> service.confirmFlagged(societyId, p.getId(), reviewer, null));
        assertEquals("FLAGGED", p.getStatus());
        assertEquals(450_000L, b.getAmountPaidPaise());
        assertTrue(ledger.isEmpty());
    }

    @Test
    void confirmOnAPaidOrVoidBillIs400() {
        Payment onPaid = flagged(bill(societyId, 500_000L, 500_000L, "PAID"), 1L);
        Payment onVoid = flagged(bill(societyId, 500_000L, 0L, "VOID"), 1L);
        assertThrows(BadRequestException.class, () -> service.confirmFlagged(societyId, onPaid.getId(), reviewer, null));
        assertThrows(BadRequestException.class, () -> service.confirmFlagged(societyId, onVoid.getId(), reviewer, null));
        assertTrue(ledger.isEmpty());
    }

    @Test
    void confirmingTwiceIsAConflictAndAppliesOnce() {
        Bill b = bill(societyId, 500_000L, 0L, "PENDING");
        Payment p = flagged(b, 100_000L);
        service.confirmFlagged(societyId, p.getId(), reviewer, null);

        assertThrows(ConflictException.class, () -> service.confirmFlagged(societyId, p.getId(), reviewer, null));
        assertEquals(100_000L, b.getAmountPaidPaise());
        assertEquals(2, ledger.size());
    }

    @Test
    void confirmFromAnotherSocietyIsNotFound() {
        Payment theirs = flagged(bill(otherSociety, 500_000L, 0L, "PENDING"), 100_000L);
        assertThrows(ResourceNotFoundException.class, () -> service.confirmFlagged(societyId, theirs.getId(), reviewer, null));
        assertEquals("FLAGGED", theirs.getStatus());
        assertTrue(ledger.isEmpty());
    }

    @Test
    void rejectMarksFailedWithTheNoteAndWritesNoLedger() {
        Bill b = bill(societyId, 500_000L, 0L, "PENDING");
        Payment p = flagged(b, 100_000L);

        Payment result = service.rejectFlagged(societyId, p.getId(), "Same receipt entered twice", reviewer);

        assertEquals("FAILED", result.getStatus());
        assertTrue(result.getNotes().contains("Same receipt entered twice"));
        assertEquals(0L, b.getAmountPaidPaise());
        assertTrue(ledger.isEmpty());
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void rejectNeedsANote() {
        Payment p = flagged(bill(societyId, 500_000L, 0L, "PENDING"), 100_000L);
        assertThrows(BadRequestException.class, () -> service.rejectFlagged(societyId, p.getId(), null, reviewer));
        assertThrows(BadRequestException.class, () -> service.rejectFlagged(societyId, p.getId(), "  ", reviewer));
        assertEquals("FLAGGED", p.getStatus());
    }

    @Test
    void rejectFromAnotherSocietyIsNotFound() {
        Payment theirs = flagged(bill(otherSociety, 500_000L, 0L, "PENDING"), 100_000L);
        assertThrows(ResourceNotFoundException.class,
                () -> service.rejectFlagged(societyId, theirs.getId(), "dup", reviewer));
        assertEquals("FLAGGED", theirs.getStatus());
    }

    @Test
    void rejectingAConfirmedPaymentIsAConflict() {
        Payment p = flagged(bill(societyId, 500_000L, 0L, "PENDING"), 100_000L);
        p.setStatus("CONFIRMED");
        assertThrows(ConflictException.class, () -> service.rejectFlagged(societyId, p.getId(), "dup", reviewer));
    }
}
