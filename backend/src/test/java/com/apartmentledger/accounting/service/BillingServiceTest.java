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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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
    private PaymentDetailsService paymentDetailsService;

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
        flat1.setFlatNumber("101");
        flat1.setId(UUID.randomUUID());
        flat1.setSocietyId(societyId);

        Flat flat2 = new Flat();
        flat2.setFlatNumber("101");
        flat2.setId(UUID.randomUUID());
        flat2.setSocietyId(societyId);

        GenerateBillsRequest request = new GenerateBillsRequest();
        request.setSocietyId(societyId);
        request.setBillingMonth(BillingMonths.latest());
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
        AdvanceService realAdvance = new AdvanceService(realLedger, ledgerRepo, billRepository, paymentRepo,
                AdvanceServiceTest.FakeLedger.flats(societyId));
        BillingService service = new BillingService(billRepository, billingConfigRepository, flatBillingConfigRepository,
                flatRepository, residentRepository, realLedger, realAdvance, null, paymentDetailsService, paymentRepo, eventPublisher);

        Flat flat = new Flat();
        flat.setFlatNumber("101");
        flat.setId(UUID.randomUUID());
        flat.setSocietyId(societyId);
        realAdvance.recordAdvance(societyId, flat.getId(), "A101", 200000L, "ADVANCE", null, "credit", null);

        BillingConfig config = new BillingConfig();
        config.setSocietyId(societyId);
        config.setDefaultMaintenancePaise(500000L);
        config.setDueDayOfMonth(10);
        GenerateBillsRequest request = new GenerateBillsRequest();
        request.setSocietyId(societyId);
        request.setBillingMonth(BillingMonths.latest());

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
    void generateBills_notifiesEveryActiveResidentOfTheFlat_notInactive() {
        BillingConfig config = new BillingConfig();
        config.setSocietyId(societyId);
        config.setDefaultMaintenancePaise(500000L);
        config.setDueDayOfMonth(10);
        Flat flat = new Flat();
        flat.setFlatNumber("101");
        flat.setId(UUID.randomUUID());
        flat.setSocietyId(societyId);

        // Inactive resident first, as findByFlatId(..).findFirst() used to pick it.
        com.apartmentledger.auth.entity.Resident gone = resident(flat.getId(), "INACTIVE", "OLD-01");
        com.apartmentledger.auth.entity.Resident a = resident(flat.getId(), "ACTIVE", "A-101");
        com.apartmentledger.auth.entity.Resident b = resident(flat.getId(), "ACTIVE", "A-101");
        List<com.apartmentledger.auth.entity.Resident> residents = List.of(gone, a, b);
        lenient().when(residentRepository.findByFlatId(flat.getId())).thenReturn(residents);
        when(residentRepository.findByFlatIdAndStatus(eq(flat.getId()), anyString())).thenAnswer(i -> residents.stream()
                .filter(r -> r.getStatus().equals(i.getArgument(1))).toList());

        GenerateBillsRequest request = new GenerateBillsRequest();
        request.setSocietyId(societyId);
        request.setBillingMonth(BillingMonths.latest());
        when(billingConfigRepository.findBySocietyId(societyId)).thenReturn(Optional.of(config));
        when(flatRepository.findBySocietyId(societyId)).thenReturn(List.of(flat));
        when(billRepository.save(any(Bill.class))).thenAnswer(i -> i.getArguments()[0]);

        var result = billingService.generateBills(request, UUID.randomUUID());

        org.mockito.ArgumentCaptor<Object> events = org.mockito.ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, times(2)).publishEvent(events.capture());
        List<UUID> notified = events.getAllValues().stream()
                .map(e -> ((com.apartmentledger.accounting.event.BillGeneratedEvent) e).residentId()).toList();
        assertEquals(List.of(a.getId(), b.getId()), notified);
        assertEquals("A-101", result.bills().get(0).getAptCode(), "apt code comes from an active resident");
    }

    @Test
    void generateBills_aptCodeFallsBackToAnyResidentThenTheFlatsOwnLabel() {
        BillingConfig config = new BillingConfig();
        config.setSocietyId(societyId);
        config.setDefaultMaintenancePaise(500000L);
        config.setDueDayOfMonth(10);
        Flat withFormer = new Flat();
        withFormer.setFlatNumber("101");
        withFormer.setId(UUID.randomUUID());
        Flat empty = new Flat();
        empty.setId(UUID.randomUUID());
        empty.setBlock("Tower C");
        empty.setFlatNumber("1204");
        when(residentRepository.findByFlatIdAndStatus(any(), eq("ACTIVE"))).thenReturn(List.of());
        when(residentRepository.findByFlatId(withFormer.getId()))
                .thenReturn(List.of(resident(withFormer.getId(), "INACTIVE", "B-202")));
        when(residentRepository.findByFlatId(empty.getId())).thenReturn(List.of());
        GenerateBillsRequest request = new GenerateBillsRequest();
        request.setSocietyId(societyId);
        request.setBillingMonth(BillingMonths.latest());
        when(billingConfigRepository.findBySocietyId(societyId)).thenReturn(Optional.of(config));
        when(flatRepository.findBySocietyId(societyId)).thenReturn(List.of(withFormer, empty));
        when(billRepository.save(any(Bill.class))).thenAnswer(i -> i.getArguments()[0]);

        var bills = billingService.generateBills(request, UUID.randomUUID()).bills();

        assertEquals("B-202", bills.get(0).getAptCode());
        assertEquals("Tower C-1204", bills.get(1).getAptCode());
        verify(eventPublisher, never()).publishEvent(any());
    }

    private static com.apartmentledger.auth.entity.Resident resident(UUID flatId, String status, String aptCode) {
        com.apartmentledger.auth.entity.Resident r = new com.apartmentledger.auth.entity.Resident();
        r.setId(UUID.randomUUID());
        r.setFlatId(flatId);
        r.setStatus(status);
        r.setAptCode(aptCode);
        r.setEmail(UUID.randomUUID() + "@example.com");
        return r;
    }

    @Test
    void noBillIsCreatedWithoutPaymentDetails() {
        doThrow(new com.apartmentledger.common.exception.BadRequestException("none", "PAYMENT_DETAILS_MISSING"))
                .when(paymentDetailsService).requireConfigured(societyId);
        GenerateBillsRequest request = new GenerateBillsRequest();
        request.setSocietyId(societyId);
        request.setBillingMonth(BillingMonths.latest());
        var charge = new com.apartmentledger.accounting.dto.SpecialChargeRequest(
                UUID.randomUUID(), "Lift repair", 10_000L, LocalDate.of(2030, 1, 1));

        for (org.junit.jupiter.api.function.Executable create : List.<org.junit.jupiter.api.function.Executable>of(
                () -> billingService.generateBills(request, UUID.randomUUID()),
                () -> billingService.createSpecialCharge(societyId, charge, UUID.randomUUID()))) {
            var e = assertThrows(com.apartmentledger.common.exception.BadRequestException.class, create);
            assertEquals("PAYMENT_DETAILS_MISSING", e.getCode());
        }
        verifyNoInteractions(billRepository, ledgerService, eventPublisher);
    }

    @Test
    void generateBills_throwsWhenNoBillingConfig() {
        GenerateBillsRequest request = new GenerateBillsRequest();
        request.setSocietyId(societyId);
        request.setBillingMonth(BillingMonths.latest());
        request.setDescription("Oct 2023 Maintenance");

        when(billingConfigRepository.findBySocietyId(societyId)).thenReturn(Optional.empty());

        assertThrows(com.apartmentledger.common.exception.BadRequestException.class,
                () -> billingService.generateBills(request, UUID.randomUUID()));

        verify(billingConfigRepository, never()).save(any(BillingConfig.class));
        verify(billRepository, never()).save(any(Bill.class));
    }
}
