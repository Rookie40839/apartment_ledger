package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.AdvanceBalanceDto;
import com.apartmentledger.accounting.dto.BalanceSheetResponse;
import com.apartmentledger.accounting.dto.FlatLedgerEntryDto;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.common.exception.BadRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Runs AdvanceService over a real LedgerService backed by an in-memory ledger,
 * so the exact entry pairs and the resulting balance sheet can be checked.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class AdvanceServiceTest {

    @Mock
    private LedgerEntryRepository ledgerEntryRepository;
    @Mock
    private BillRepository billRepository;
    @Mock
    private PaymentRepository paymentRepository;

    private final List<LedgerEntry> ledger = new ArrayList<>();
    private LedgerService ledgerService;
    private AdvanceService advanceService;

    private UUID societyId;
    private UUID flatId;
    private UUID actorId;

    @BeforeEach
    void setUp() {
        societyId = UUID.randomUUID();
        flatId = UUID.randomUUID();
        actorId = UUID.randomUUID();
        FakeLedger.wire(ledgerEntryRepository, ledger);
        when(paymentRepository.save(any(Payment.class))).thenAnswer(i -> {
            Payment p = i.getArgument(0);
            if (p.getId() == null) p.setId(UUID.randomUUID());
            return p;
        });
        when(billRepository.save(any(Bill.class))).thenAnswer(i -> i.getArgument(0));
        ledgerService = new LedgerService(ledgerEntryRepository);
        advanceService = new AdvanceService(ledgerService, ledgerEntryRepository, billRepository, paymentRepository,
                FakeLedger.flats(societyId));
    }

    private List<LedgerEntry> entriesFor(String referenceType) {
        return ledger.stream().filter(e -> referenceType.equals(e.getReferenceType())).toList();
    }

    private static void assertEntry(LedgerEntry e, String account, String side, long amount) {
        assertEquals(account, e.getAccountType());
        assertEquals(side, e.getEntryType());
        assertEquals(amount, e.getAmountPaise());
    }

    private Bill billOwing(long totalPaise, long paidPaise) {
        Bill bill = new Bill();
        bill.setId(UUID.randomUUID());
        bill.setSocietyId(societyId);
        bill.setFlatId(flatId);
        bill.setAptCode("A101");
        bill.setBaseAmountPaise(totalPaise);
        bill.setTotalPaise(totalPaise);
        bill.setAmountPaidPaise(paidPaise);
        bill.setStatus(paidPaise > 0 ? "PARTIALLY_PAID" : "PENDING");
        when(billRepository.findByIdForUpdate(bill.getId())).thenReturn(Optional.of(bill));
        return bill;
    }

    private void postBill(Bill bill) {
        ledgerService.recordEntry(societyId, flatId, "A101", "ACCOUNTS_RECEIVABLE", "DEBIT", bill.getTotalPaise(),
                "bill", "BILL", bill.getId(), actorId);
        ledgerService.recordEntry(societyId, flatId, "A101", "MAINTENANCE_INCOME", "CREDIT", bill.getTotalPaise(),
                "bill", "BILL", bill.getId(), actorId);
    }

    @Test
    void recordAdvance_postsDebitBankCreditResidentAdvance() {
        UUID ref = UUID.randomUUID();
        advanceService.recordAdvance(societyId, flatId, "A101", 50_000L, "ADVANCE", ref, "Overpayment", actorId);

        assertEquals(2, ledger.size());
        assertEntry(ledger.get(0), "BANK", "DEBIT", 50_000L);
        assertEntry(ledger.get(1), "RESIDENT_ADVANCE", "CREDIT", 50_000L);
        ledger.forEach(e -> {
            assertEquals("ADVANCE", e.getReferenceType());
            assertEquals(ref, e.getReferenceId());
            assertEquals(flatId, e.getFlatId());
        });
        assertEquals(50_000L, advanceService.balance(societyId, flatId));
    }

    @Test
    void moveToAdvance_postsDebitReceivableCreditResidentAdvance() {
        UUID ref = UUID.randomUUID();
        advanceService.moveToAdvance(societyId, flatId, "A101", 20_000L, "BILL_VOID", ref, "Void after part payment", actorId);

        assertEquals(2, ledger.size());
        assertEntry(ledger.get(0), "ACCOUNTS_RECEIVABLE", "DEBIT", 20_000L);
        assertEntry(ledger.get(1), "RESIDENT_ADVANCE", "CREDIT", 20_000L);
        ledger.forEach(e -> assertEquals("BILL_VOID", e.getReferenceType()));
        assertEquals(20_000L, advanceService.balance(societyId, flatId));
    }

    @Test
    void recordAdvance_rejectsNonPositiveAmount() {
        assertThrows(BadRequestException.class, () ->
                advanceService.recordAdvance(societyId, flatId, "A101", 0L, "ADVANCE", null, "x", actorId));
        assertTrue(ledger.isEmpty());
    }

    @Test
    void applyAdvanceToBill_partialCover_createsAdvancePaymentAndPair() {
        advanceService.recordAdvance(societyId, flatId, "A101", 30_000L, "ADVANCE", null, "credit", actorId);
        Bill bill = billOwing(100_000L, 0L);

        Payment payment = advanceService.applyAdvanceToBill(societyId, bill.getId(), actorId);

        assertNotNull(payment);
        assertEquals("ADVANCE", payment.getPaymentMethod());
        assertEquals("CONFIRMED", payment.getStatus());
        assertEquals(30_000L, payment.getAmountPaise());
        assertEquals(bill.getId(), payment.getBillId());

        List<LedgerEntry> applied = entriesFor("ADVANCE_APPLIED");
        assertEquals(2, applied.size());
        assertEntry(applied.get(0), "RESIDENT_ADVANCE", "DEBIT", 30_000L);
        assertEntry(applied.get(1), "ACCOUNTS_RECEIVABLE", "CREDIT", 30_000L);
        applied.forEach(e -> assertEquals(payment.getId(), e.getReferenceId()));

        assertEquals(30_000L, bill.getAmountPaidPaise());
        assertEquals("PARTIALLY_PAID", bill.getStatus());
        assertEquals(0L, advanceService.balance(societyId, flatId));
        verify(billRepository).findByIdForUpdate(bill.getId());
    }

    @Test
    void applyAdvanceToBill_creditExceedsOutstanding_paysOnlyOutstanding() {
        advanceService.recordAdvance(societyId, flatId, "A101", 150_000L, "ADVANCE", null, "credit", actorId);
        Bill bill = billOwing(100_000L, 40_000L);

        Payment payment = advanceService.applyAdvanceToBill(societyId, bill.getId(), actorId);

        assertEquals(60_000L, payment.getAmountPaise());
        assertEquals(100_000L, bill.getAmountPaidPaise());
        assertEquals("PAID", bill.getStatus());
        assertEquals(90_000L, advanceService.balance(societyId, flatId));
    }

    @Test
    void applyAdvanceToBill_noCredit_doesNothing() {
        Bill bill = billOwing(100_000L, 0L);

        assertNull(advanceService.applyAdvanceToBill(societyId, bill.getId(), actorId));

        assertTrue(ledger.isEmpty());
        verify(paymentRepository, never()).save(any());
        assertEquals("PENDING", bill.getStatus());
    }

    @Test
    void applyAdvanceToBill_otherSociety_rejected() {
        advanceService.recordAdvance(societyId, flatId, "A101", 10_000L, "ADVANCE", null, "credit", actorId);
        Bill bill = billOwing(100_000L, 0L);

        assertThrows(BadRequestException.class,
                () -> advanceService.applyAdvanceToBill(UUID.randomUUID(), bill.getId(), actorId));
    }

    @Test
    void recordRefund_postsDebitResidentAdvanceCreditBank() {
        advanceService.recordAdvance(societyId, flatId, "A101", 50_000L, "ADVANCE", null, "credit", actorId);

        advanceService.recordRefund(societyId, flatId, 20_000L, "cheque 1234", actorId);

        List<LedgerEntry> refund = entriesFor("REFUND");
        assertEquals(2, refund.size());
        assertEntry(refund.get(0), "RESIDENT_ADVANCE", "DEBIT", 20_000L);
        assertEntry(refund.get(1), "BANK", "CREDIT", 20_000L);
        assertEquals(refund.get(0).getReferenceId(), refund.get(1).getReferenceId());
        assertEquals("A101", refund.get(0).getAptCode());
        assertEquals(30_000L, advanceService.balance(societyId, flatId));
    }

    @Test
    void recordRefund_aboveBalance_rejected() {
        advanceService.recordAdvance(societyId, flatId, "A101", 10_000L, "ADVANCE", null, "credit", actorId);

        assertThrows(BadRequestException.class,
                () -> advanceService.recordRefund(societyId, flatId, 10_001L, "too much", actorId));
        assertTrue(entriesFor("REFUND").isEmpty());
    }

    @Test
    void recordRefund_noAdvance_rejected() {
        assertThrows(BadRequestException.class,
                () -> advanceService.recordRefund(societyId, flatId, 1L, null, actorId));
        assertTrue(ledger.isEmpty());
    }

    @Test
    void balanceSheet_balancesAfterAdvanceApplyAndRefund() {
        Bill bill = billOwing(100_000L, 0L);
        postBill(bill);
        assertTrue(ledgerService.getBalanceSheet(societyId).balanced());

        advanceService.recordAdvance(societyId, flatId, "A101", 150_000L, "ADVANCE", null, "credit", actorId);
        BalanceSheetResponse afterAdvance = ledgerService.getBalanceSheet(societyId);
        assertTrue(afterAdvance.balanced());
        assertEquals(150_000L, afterAdvance.liabilitiesPaise().get("RESIDENT_ADVANCE"));

        advanceService.applyAdvanceToBill(societyId, bill.getId(), actorId);
        BalanceSheetResponse afterApply = ledgerService.getBalanceSheet(societyId);
        assertTrue(afterApply.balanced());
        assertEquals(50_000L, afterApply.liabilitiesPaise().get("RESIDENT_ADVANCE"));
        assertEquals(0L, afterApply.assetsPaise().get("ACCOUNTS_RECEIVABLE"));

        advanceService.recordRefund(societyId, flatId, 20_000L, "refund", actorId);
        BalanceSheetResponse afterRefund = ledgerService.getBalanceSheet(societyId);
        assertTrue(afterRefund.balanced());
        assertEquals(30_000L, afterRefund.totalLiabilitiesPaise());
        assertEquals(30_000L, afterRefund.liabilitiesAndEquityPaise().get("RESIDENT_ADVANCE"));
        assertEquals(130_000L, afterRefund.totalAssetsPaise()); // bank 150000 - 20000
        assertEquals(100_000L, afterRefund.liabilitiesAndEquityPaise().get("RETAINED_SURPLUS"));
        assertEquals(130_000L, afterRefund.totalLiabilitiesAndEquityPaise());
    }

    @Test
    void flatLedger_carriesAdvanceBalance() {
        Bill bill = billOwing(100_000L, 0L);
        postBill(bill);
        advanceService.recordAdvance(societyId, flatId, "A101", 25_000L, "ADVANCE", null, "credit", actorId);

        List<FlatLedgerEntryDto> rows = ledgerService.getFlatLedger(societyId, flatId);

        assertEquals(1, rows.size()); // AR view unchanged: only the bill debit
        assertEquals(100_000L, rows.get(0).runningBalancePaise());
        assertEquals(25_000L, rows.get(0).advanceBalancePaise());
    }

    @Test
    void listPositiveBalances_skipsFlatsWithZeroCredit() {
        UUID otherFlat = UUID.randomUUID();
        advanceService.recordAdvance(societyId, flatId, "A101", 10_000L, "ADVANCE", null, "credit", actorId);
        advanceService.recordAdvance(societyId, otherFlat, "B202", 5_000L, "ADVANCE", null, "credit", actorId);
        advanceService.recordRefund(societyId, otherFlat, 5_000L, "all", actorId);

        List<AdvanceBalanceDto> list = advanceService.listPositiveBalances(societyId);

        assertEquals(1, list.size());
        assertEquals(flatId, list.get(0).flatId());
        assertEquals("A101", list.get(0).aptCode());
        assertEquals(10_000L, list.get(0).balancePaise());
    }

    /** Backs a mocked LedgerEntryRepository with a list, for the finders the services use. */
    public static final class FakeLedger {
        public static void wire(LedgerEntryRepository repo, List<LedgerEntry> ledger) {
            lenient().when(repo.save(any(LedgerEntry.class))).thenAnswer(i -> {
                LedgerEntry e = i.getArgument(0);
                e.setId(UUID.randomUUID());
                ledger.add(e);
                return e;
            });
            lenient().when(repo.findBySocietyIdAndFlatIdAndAccountTypeOrderByCreatedAtAsc(any(), any(), anyString()))
                    .thenAnswer(i -> ledger.stream()
                            .filter(e -> e.getSocietyId().equals(i.getArgument(0))
                                    && i.getArgument(1).equals(e.getFlatId())
                                    && e.getAccountType().equals(i.getArgument(2)))
                            .toList());
            lenient().when(repo.findBySocietyIdAndAccountTypeOrderByCreatedAtDesc(any(), anyString()))
                    .thenAnswer(i -> newestFirst(ledger).stream()
                            .filter(e -> e.getSocietyId().equals(i.getArgument(0))
                                    && e.getAccountType().equals(i.getArgument(1)))
                            .toList());
            lenient().when(repo.findByReferenceTypeAndReferenceId(anyString(), any()))
                    .thenAnswer(i -> ledger.stream()
                            .filter(e -> i.getArgument(0).equals(e.getReferenceType())
                                    && i.getArgument(1).equals(e.getReferenceId()))
                            .toList());
            lenient().when(repo.existsByRazorpayPaymentIdAndAccountType(anyString(), anyString()))
                    .thenAnswer(i -> ledger.stream()
                            .anyMatch(e -> i.getArgument(0).equals(e.getRazorpayPaymentId())
                                    && i.getArgument(1).equals(e.getAccountType())));
            lenient().when(repo.sumByAccount(any()))
                    .thenAnswer(i -> ledger.stream()
                            .filter(e -> e.getSocietyId().equals(i.getArgument(0)))
                            .map(LedgerEntry::getAccountType).distinct()
                            .map(account -> new Totals(account, sum(ledger, i.getArgument(0), account, "DEBIT"),
                                    sum(ledger, i.getArgument(0), account, "CREDIT")))
                            .toList());
        }

        private record Totals(String getAccount, long getDebitPaise, long getCreditPaise)
                implements LedgerEntryRepository.AccountTotals {
        }

        private static long sum(List<LedgerEntry> ledger, UUID societyId, String account, String type) {
            return ledger.stream().filter(e -> e.getSocietyId().equals(societyId) && e.getAccountType().equals(account)
                    && e.getEntryType().equals(type)).mapToLong(LedgerEntry::getAmountPaise).sum();
        }

        /** A FlatRepository whose row lock finds any flat id as a flat of [societyId]. */
        public static com.apartmentledger.auth.repository.FlatRepository flats(UUID societyId) {
            com.apartmentledger.auth.repository.FlatRepository flats =
                    org.mockito.Mockito.mock(com.apartmentledger.auth.repository.FlatRepository.class);
            lenient().when(flats.findByIdForUpdate(any())).thenAnswer(i -> {
                com.apartmentledger.auth.entity.Flat f = new com.apartmentledger.auth.entity.Flat();
                f.setId(i.getArgument(0));
                f.setSocietyId(societyId);
                return Optional.of(f);
            });
            return flats;
        }

        private static List<LedgerEntry> newestFirst(List<LedgerEntry> ledger) {
            List<LedgerEntry> copy = new ArrayList<>(ledger);
            java.util.Collections.reverse(copy);
            return copy;
        }
    }
}
