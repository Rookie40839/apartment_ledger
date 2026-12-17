package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.CollectionReportResponse;
import com.apartmentledger.accounting.dto.DefaulterReportResponse;
import com.apartmentledger.accounting.dto.ProfitAndLossResponse;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.common.AppTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReportCorrectnessTest {

    @Mock private BillRepository billRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private LedgerEntryRepository ledgerEntryRepository;
    @Mock private com.apartmentledger.auth.repository.AdminRepository adminRepository;
    @Mock private com.apartmentledger.auth.repository.ResidentRepository residentRepository;
    @org.mockito.InjectMocks private PaymentAuditTrail auditTrail;

    private final UUID societyId = UUID.randomUUID();

    @Test
    void collections_countOnlyConfirmed_andShowFlaggedSeparately() {
        UUID flatId = UUID.randomUUID();
        UUID flaggedOnlyFlat = UUID.randomUUID();
        when(paymentRepository.findBySocietyIdOrderByPaymentDateDesc(societyId)).thenReturn(List.of(
                payment(flatId, 300_000L, "CONFIRMED", LocalDate.of(2026, 11, 5)),
                payment(flatId, 300_000L, "FLAGGED", LocalDate.of(2026, 11, 6)),
                payment(flatId, 50_000L, "FAILED", LocalDate.of(2026, 11, 7)),
                payment(flaggedOnlyFlat, 20_000L, "FLAGGED", LocalDate.of(2026, 11, 8))));

        List<CollectionReportResponse> rows = new ReportService(billRepository, paymentRepository, auditTrail, null, null, null)
                .getCollectionReport(societyId);

        CollectionReportResponse row = rows.stream().filter(r -> r.getFlatId().equals(flatId)).findFirst().orElseThrow();
        assertEquals(300_000L, row.getTotalCollectedPaise());
        assertEquals(1, row.getPaymentsCount());
        assertEquals(300_000L, row.getFlaggedPaise());
        assertEquals(LocalDate.of(2026, 11, 5), row.getLastPaymentDate(), "a flagged payment is not the last collection");

        CollectionReportResponse other = rows.stream().filter(r -> r.getFlatId().equals(flaggedOnlyFlat)).findFirst().orElseThrow();
        assertEquals(0L, other.getTotalCollectedPaise());
        assertEquals(20_000L, other.getFlaggedPaise());
        assertNull(other.getLastPaymentDate());
    }

    @Test
    void defaulters_excludeBillsNotYetDue_andFullyPaid() {
        UUID lateFlat = UUID.randomUUID();
        UUID notDueFlat = UUID.randomUUID();
        LocalDate today = AppTime.today();
        when(billRepository.findBySocietyIdAndStatusIn(eq(societyId), any())).thenReturn(List.of(
                bill(lateFlat, today.minusDays(1), 500_000L, 100_000L),
                bill(lateFlat, today.minusDays(40), 500_000L, 500_000L), // nothing outstanding
                bill(notDueFlat, today.plusDays(1), 500_000L, 0L),        // due tomorrow
                bill(notDueFlat, today, 500_000L, 0L)));                  // due today, not yet late

        List<DefaulterReportResponse> rows = new ReportService(billRepository, paymentRepository, auditTrail, null, null, null)
                .getDefaultersReport(societyId);

        assertEquals(1, rows.size());
        assertEquals(lateFlat, rows.get(0).getFlatId());
        assertEquals(400_000L, rows.get(0).getTotalDuePaise());
        assertEquals(1, rows.get(0).getUnpaidBillsCount());
    }

    @Test
    void profitAndLoss_usesIstDayBoundaries() {
        List<LedgerEntry> ledger = new ArrayList<>();
        LedgerEntry early = new LedgerEntry();
        early.setSocietyId(societyId);
        early.setAccountType("MAINTENANCE_INCOME");
        early.setEntryType("CREDIT");
        early.setAmountPaise(500_000L);
        early.setCreatedAt(ZonedDateTime.parse("2026-12-01T01:00:00+05:30")); // 2026-11-30T19:30Z
        ledger.add(early);
        when(ledgerEntryRepository.findBySocietyIdAndCreatedAtBetweenOrderByCreatedAtAsc(eq(societyId), any(), any()))
                .thenAnswer(i -> {
                    ZonedDateTime from = i.getArgument(1);
                    ZonedDateTime to = i.getArgument(2);
                    return ledger.stream().filter(e -> !e.getCreatedAt().isBefore(from) && !e.getCreatedAt().isAfter(to)).toList();
                });
        LedgerService ledgerService = new LedgerService(ledgerEntryRepository);

        ProfitAndLossResponse dec1 = ledgerService.getProfitAndLoss(societyId, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1));
        ProfitAndLossResponse nov30 = ledgerService.getProfitAndLoss(societyId, LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 30));

        assertEquals(500_000L, dec1.totalIncomePaise());
        assertEquals(0L, nov30.totalIncomePaise());
    }

    @Test
    void appTimeIsIndia() {
        assertEquals("Asia/Kolkata", AppTime.ZONE.getId());
    }

    private static Payment payment(UUID flatId, long amount, String status, LocalDate date) {
        Payment p = new Payment();
        p.setId(UUID.randomUUID());
        p.setFlatId(flatId);
        p.setAptCode("A1");
        p.setAmountPaise(amount);
        p.setStatus(status);
        p.setPaymentDate(date);
        return p;
    }

    private static Bill bill(UUID flatId, LocalDate due, long total, long paid) {
        Bill b = new Bill();
        b.setId(UUID.randomUUID());
        b.setFlatId(flatId);
        b.setAptCode("A1");
        b.setDueDate(due);
        b.setTotalPaise(total);
        b.setAmountPaidPaise(paid);
        b.setStatus(paid > 0 ? "PARTIALLY_PAID" : "PENDING");
        return b;
    }
}
