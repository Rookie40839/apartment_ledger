package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.GenerateBillsRequest;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.BillingConfig;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.BillingConfigRepository;
import com.apartmentledger.accounting.repository.FlatBillingConfigRepository;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class BillingServiceTest {

    @Mock
    private BillRepository billRepository;

    @Mock
    private BillingConfigRepository billingConfigRepository;

    @Mock
    private FlatBillingConfigRepository flatBillingConfigRepository;

    @Mock
    private FlatRepository flatRepository;

    @Mock
    private ResidentRepository residentRepository;

    @Mock
    private LedgerService ledgerService;

    @Mock
    private AdvanceService advanceService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private BillingService billingService;

    private UUID societyId;

    @BeforeEach
    void setUp() {
        societyId = UUID.randomUUID();
    }

    @Test
    void testGenerateMonthlyBills() {
        BillingConfig config = new BillingConfig();
        config.setSocietyId(societyId);
        config.setDefaultMaintenancePaise(500000L); // 5000 rs
        config.setDueDayOfMonth(10); // Prevent NPE from auto-unboxing null Integer

        Flat flat1 = new Flat();
        flat1.setId(UUID.randomUUID());
        flat1.setSocietyId(societyId);

        Flat flat2 = new Flat();
        flat2.setId(UUID.randomUUID());
        flat2.setSocietyId(societyId);

        GenerateBillsRequest request = new GenerateBillsRequest();
        request.setSocietyId(societyId);
        request.setBillingMonth(LocalDate.of(2023, 10, 1));
        request.setDescription("Oct 2023 Maintenance");

        when(billingConfigRepository.findBySocietyId(societyId)).thenReturn(Optional.of(config));
        when(flatRepository.findBySocietyId(societyId)).thenReturn(List.of(flat1, flat2));
        when(residentRepository.findByFlatId(any())).thenReturn(List.of());
        when(billRepository.save(any(Bill.class))).thenAnswer(i -> i.getArguments()[0]);

        var result = billingService.generateBills(request, UUID.randomUUID());

        assertEquals(2, result.created());
        assertEquals(0, result.skippedExisting());
        assertEquals(2, result.bills().size());

        verify(billRepository, times(2)).save(any(Bill.class));
        verify(ledgerService, times(2)).recordEntry(eq(societyId), any(), anyString(), eq("ACCOUNTS_RECEIVABLE"), eq("DEBIT"), eq(500000L), any(), eq("BILL"), any(), any());
        verify(ledgerService, times(2)).recordEntry(eq(societyId), any(), anyString(), eq("MAINTENANCE_INCOME"), eq("CREDIT"), eq(500000L), any(), eq("BILL"), any(), any());
        verify(advanceService, times(2)).applyAdvanceToBill(eq(societyId), any(), any());
    }

    @Test
    void generateBills_consumesExistingAdvance() {
        // Real ledger and advance services over an in-memory ledger.
        com.apartmentledger.accounting.repository.LedgerEntryRepository ledgerRepo =
                mock(com.apartmentledger.accounting.repository.LedgerEntryRepository.class);
        com.apartmentledger.accounting.repository.PaymentRepository paymentRepo =
                mock(com.apartmentledger.accounting.repository.PaymentRepository.class);
        List<com.apartmentledger.accounting.entity.LedgerEntry> ledger = new java.util.ArrayList<>();
        AdvanceServiceTest.FakeLedger.wire(ledgerRepo, ledger);
        when(paymentRepo.save(any())).thenAnswer(i -> {
            com.apartmentledger.accounting.entity.Payment p = i.getArgument(0);
            p.setId(UUID.randomUUID());
            return p;
        });
        LedgerService realLedger = new LedgerService(ledgerRepo);
        AdvanceService realAdvance = new AdvanceService(realLedger, ledgerRepo, billRepository, paymentRepo);
        BillingService service = new BillingService(billRepository, billingConfigRepository, flatBillingConfigRepository,
                flatRepository, residentRepository, realLedger, realAdvance, null, eventPublisher);

        Flat flat = new Flat();
        flat.setId(UUID.randomUUID());
        flat.setSocietyId(societyId);
        realAdvance.recordAdvance(societyId, flat.getId(), "A101", 200000L, "ADVANCE", null, "credit", null);

        BillingConfig config = new BillingConfig();
        config.setSocietyId(societyId);
        config.setDefaultMaintenancePaise(500000L);
        config.setDueDayOfMonth(10);
        GenerateBillsRequest request = new GenerateBillsRequest();
        request.setSocietyId(societyId);
        request.setBillingMonth(LocalDate.of(2023, 11, 1));

        java.util.Map<UUID, Bill> bills = new java.util.HashMap<>();
        when(billingConfigRepository.findBySocietyId(societyId)).thenReturn(Optional.of(config));
        when(flatRepository.findBySocietyId(societyId)).thenReturn(List.of(flat));
        when(residentRepository.findByFlatId(any())).thenReturn(List.of());
        when(billRepository.save(any(Bill.class))).thenAnswer(i -> {
            Bill b = i.getArgument(0);
            if (b.getId() == null) b.setId(UUID.randomUUID());
            bills.put(b.getId(), b);
            return b;
        });
        when(billRepository.findByIdForUpdate(any())).thenAnswer(i -> Optional.ofNullable(bills.get(i.getArgument(0))));

        var result = service.generateBills(request, UUID.randomUUID());

        Bill bill = result.bills().get(0);
        assertEquals(200000L, bill.getAmountPaidPaise());
        assertEquals("PARTIALLY_PAID", bill.getStatus());
        assertEquals(0L, realAdvance.balance(societyId, flat.getId()));
        assertEquals(2, ledger.stream().filter(e -> "ADVANCE_APPLIED".equals(e.getReferenceType())).count());
        assertTrue(realLedger.getBalanceSheet(societyId).balanced());
    }

    @Test
    void generateBills_throwsWhenNoBillingConfig() {
        GenerateBillsRequest request = new GenerateBillsRequest();
        request.setSocietyId(societyId);
        request.setBillingMonth(LocalDate.of(2023, 10, 1));
        request.setDescription("Oct 2023 Maintenance");

        when(billingConfigRepository.findBySocietyId(societyId)).thenReturn(Optional.empty());

        assertThrows(com.apartmentledger.common.exception.BadRequestException.class,
                () -> billingService.generateBills(request, UUID.randomUUID()));

        verify(billingConfigRepository, never()).save(any(BillingConfig.class));
        verify(billRepository, never()).save(any(Bill.class));
    }
}
