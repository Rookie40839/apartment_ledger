package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.BillingConfig;
import com.apartmentledger.accounting.entity.Expense;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.entity.RecurringExpenseTemplate;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.BillingConfigRepository;
import com.apartmentledger.accounting.repository.ExpenseRepository;
import com.apartmentledger.accounting.repository.LateFeeWaiverRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.accounting.repository.RecurringExpenseTemplateRepository;
import com.apartmentledger.accounting.service.AccountingScheduler;
import com.apartmentledger.accounting.service.AdvanceServiceTest;
import com.apartmentledger.accounting.service.LedgerService;
import com.apartmentledger.accounting.service.RecurringExpenseService;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.rls.TenantContext;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * The manual scheduler endpoints run the real jobs, but only for the caller's society, and
 * leave the request's tenant context in place.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SchedulerTriggerScopeTest {

    @Mock private BillRepository billRepository;
    @Mock private com.apartmentledger.auth.repository.AdminRepository adminRepository;
    @Mock private com.apartmentledger.operations.service.NotificationService notificationService;
    @Mock private com.apartmentledger.operations.service.NotificationDispatchLog dispatchLog;
    @Mock private BillingConfigRepository billingConfigRepository;
    @Mock private LedgerEntryRepository ledgerEntryRepository;
    @Mock private SocietyRepository societyRepository;
    @Mock private TransactionTemplate transactionTemplate;
    @Mock private LateFeeWaiverRepository lateFeeWaiverRepository;
    @Mock private com.apartmentledger.accounting.repository.PaymentRepository paymentRepository;
    @Mock private RecurringExpenseTemplateRepository templateRepository;
    @Mock private ExpenseRepository expenseRepository;
    @InjectMocks private AdminAccountingController controller;

    private final List<LedgerEntry> ledger = new ArrayList<>();
    private final List<Bill> bills = new ArrayList<>();
    private final List<RecurringExpenseTemplate> templates = new ArrayList<>();
    private final List<Expense> expenses = new ArrayList<>();

    private final UUID societyA = UUID.randomUUID();
    private final UUID societyB = UUID.randomUUID();
    private ApartmentLedgerPrincipal superAdminOfA;

    @BeforeEach
    void setUp() {
        // Mid-month: on the 1st, a run missed yesterday and today's own run are both due, which is two expenses.
        AppTime.useClock(java.time.Clock.fixed(java.time.Instant.parse("2026-12-15T05:00:00Z"), AppTime.ZONE));
        AdvanceServiceTest.FakeLedger.wire(ledgerEntryRepository, ledger);
        doAnswer(i -> {
            Consumer<Object> action = i.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
        when(transactionTemplate.execute(any())).thenAnswer(i ->
                i.<org.springframework.transaction.support.TransactionCallback<?>>getArgument(0).doInTransaction(null));
        when(societyRepository.findAll()).thenReturn(List.of(society(societyA), society(societyB)));

        when(billingConfigRepository.findBySocietyId(any())).thenAnswer(i -> {
            BillingConfig c = new BillingConfig();
            c.setSocietyId(i.getArgument(0));
            c.setLateFeeType("FLAT");
            c.setLateFeeValuePaise(10_000L);
            return Optional.of(c);
        });
        when(billRepository.findBySocietyIdAndStatusIn(any(), any())).thenAnswer(i -> bills.stream()
                .filter(b -> b.getSocietyId().equals(i.getArgument(0))).toList());
        when(billRepository.findByIdForUpdate(any())).thenAnswer(i -> bills.stream()
                .filter(b -> i.getArgument(0).equals(b.getId())).findFirst());
        when(billRepository.save(any(Bill.class))).thenAnswer(i -> i.getArgument(0));
        when(lateFeeWaiverRepository.findByBillId(any())).thenReturn(List.of());

        when(templateRepository.findBySocietyIdAndActiveTrueAndNextRunAtBefore(any(), any())).thenAnswer(i -> templates.stream()
                .filter(t -> t.getSocietyId().equals(i.getArgument(0))).toList());
        // The unscoped query a cross-society run would use.
        when(templateRepository.findByActiveTrueAndNextRunAtBefore(any())).thenAnswer(i -> List.copyOf(templates));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(i -> {
            Expense e = i.getArgument(0);
            e.setId(UUID.randomUUID());
            expenses.add(e);
            return e;
        });

        LedgerService ledgerService = new LedgerService(ledgerEntryRepository);
        var alerts = new com.apartmentledger.accounting.service.CommitteeAlerts(adminRepository, notificationService,
                dispatchLog, transactionTemplate);
        when(templateRepository.findByIdForUpdate(any())).thenAnswer(i -> templates.stream()
                .filter(t -> t.getId().equals(i.getArgument(0))).findFirst());
        when(adminRepository.findById(any())).thenAnswer(i -> Optional.of(
                com.apartmentledger.auth.entity.Admin.builder().id(i.getArgument(0)).status("ACTIVE").build()));
        AccountingScheduler scheduler = new AccountingScheduler(billRepository, billingConfigRepository, ledgerService,
                paymentRepository, new com.apartmentledger.accounting.service.LateFeeService(billRepository,
                        billingConfigRepository, ledgerService, ledgerEntryRepository, lateFeeWaiverRepository),
                societyRepository, transactionTemplate, alerts);
        RecurringExpenseService recurring = new RecurringExpenseService(templateRepository, expenseRepository,
                org.mockito.Mockito.mock(com.apartmentledger.accounting.repository.ExpenseCategoryRepository.class), ledgerService, societyRepository, adminRepository, alerts, transactionTemplate);
        ReflectionTestUtils.setField(controller, "accountingScheduler", scheduler);
        ReflectionTestUtils.setField(controller, "recurringExpenseService", recurring);

        superAdminOfA = new ApartmentLedgerPrincipal(UUID.randomUUID(), societyA, "SUPER_ADMIN", "ADMIN");
        TenantContext.setTenantId(societyA); // what the JWT filter sets for this request
    }

    @AfterEach
    void tearDown() {
        AppTime.useSystemClock();
        TenantContext.clear();
    }

    @Test
    void lateFeeTrigger_changesOnlyCallersSociety() {
        Bill billA = overdueBill(societyA);
        Bill billB = overdueBill(societyB);

        controller.triggerLateFees(superAdminOfA);

        assertEquals(10_000L, billA.getLateFeePaise());
        assertEquals("OVERDUE", billA.getStatus());
        assertEquals(0L, billB.getLateFeePaise(), "society B's bill must not change");
        assertEquals(500_000L, billB.getTotalPaise());
        assertEquals("PENDING", billB.getStatus());
        assertTrue(ledger.stream().noneMatch(e -> societyB.equals(e.getSocietyId())));
        verify(societyRepository, never()).findAll();
        assertEquals(societyA, TenantContext.tenantId(), "request tenant context is left in place");
    }

    @Test
    void recurringExpenseTrigger_changesOnlyCallersSociety() {
        templates.add(template(societyA));
        templates.add(template(societyB));

        controller.triggerRecurringExpenses(superAdminOfA);

        assertEquals(1, expenses.size());
        assertEquals(societyA, expenses.get(0).getSocietyId());
        assertTrue(ledger.stream().allMatch(e -> societyA.equals(e.getSocietyId())));
        assertFalse(ledger.isEmpty());
        verify(societyRepository, never()).findAll();
        assertEquals(societyA, TenantContext.tenantId(), "request tenant context is left in place");
    }

    @Test
    void nightlyLoop_stillCoversEverySociety() {
        Bill billA = overdueBill(societyA);
        Bill billB = overdueBill(societyB);

        ((AccountingScheduler) ReflectionTestUtils.getField(controller, "accountingScheduler")).processLateFees();

        assertEquals(10_000L, billA.getLateFeePaise());
        assertEquals(10_000L, billB.getLateFeePaise());
    }

    private Bill overdueBill(UUID societyId) {
        Bill b = new Bill();
        b.setId(UUID.randomUUID());
        b.setSocietyId(societyId);
        b.setFlatId(UUID.randomUUID());
        b.setAptCode("A1");
        b.setBillingMonth(AppTime.today().minusMonths(2).withDayOfMonth(1));
        b.setBaseAmountPaise(500_000L);
        b.setTotalPaise(500_000L);
        b.setDueDate(AppTime.today().minusDays(40));
        b.setStatus("PENDING");
        bills.add(b);
        return b;
    }

    private static RecurringExpenseTemplate template(UUID societyId) {
        RecurringExpenseTemplate t = new RecurringExpenseTemplate();
        t.setId(UUID.randomUUID());
        t.setSocietyId(societyId);
        t.setTitle("Security");
        t.setCreatedBy(UUID.randomUUID());
        t.setAmountPaise(100_000L);
        t.setCronExpression("0 0 1 1 * *");
        t.setNextRunAt(AppTime.now().minusDays(1));
        t.setActive(true);
        return t;
    }

    /** W3: one society's failure is reported to it and does not stop the next one. */
    @Test
    void aFailingSocietyDoesNotStopTheNextOne() {
        TenantContext.clear();
        templates.add(template(societyB));
        doThrow(new IllegalStateException("broken")).when(templateRepository)
                .findBySocietyIdAndActiveTrueAndNextRunAtBefore(eq(societyA), any());
        UUID adminId = UUID.randomUUID();
        when(adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(eq(societyA), any(), any())).thenReturn(
                List.of(com.apartmentledger.auth.entity.Admin.builder().id(adminId).email("a@it.test").build()));
        when(dispatchLog.claim(any(), any(), any(), any(), any())).thenReturn(true);

        ((RecurringExpenseService) ReflectionTestUtils.getField(controller, "recurringExpenseService")).generateRecurringExpenses();

        assertEquals(1, expenses.size());
        assertEquals(societyB, expenses.get(0).getSocietyId());
        verify(notificationService).sendNotification(eq(societyA), eq(adminId), eq("ADMIN"), eq("RECURRING_EXPENSES_FAILED"),
                any(), contains("recurring expenses run failed"), eq("/admin"), eq("a@it.test"));
        verifyNoMoreInteractions(notificationService);
    }

    private static Society society(UUID id) {
        Society s = new Society();
        s.setId(id);
        return s;
    }
}
