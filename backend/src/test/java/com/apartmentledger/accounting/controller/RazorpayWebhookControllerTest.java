package com.apartmentledger.accounting.controller;

import com.apartmentledger.common.AppTime;

import com.apartmentledger.accounting.dto.RecordPaymentRequest;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.entity.PaymentOrder;
import com.apartmentledger.accounting.event.PaymentReceivedEvent;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.accounting.repository.PaymentOrderRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.accounting.service.AdvanceService;
import com.apartmentledger.accounting.service.AdvanceServiceTest;
import com.apartmentledger.accounting.service.LedgerService;
import com.apartmentledger.accounting.service.PaymentService;
import com.apartmentledger.accounting.service.RazorpayService;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.operations.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.TimeZone;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/**
 * Drives the webhook through the real PaymentService, AdvanceService and LedgerService
 * over in-memory bills, payments, orders and ledger.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RazorpayWebhookControllerTest {

    @Mock private RazorpayService razorpayService;
    @Mock private PaymentRepository paymentRepository;
    @Mock private com.apartmentledger.accounting.repository.PaymentSubmissionRepository submissionRepository;
    @Mock private PaymentOrderRepository paymentOrderRepository;
    @Mock private BillRepository billRepository;
    @Mock private ResidentRepository residentRepository;
    @Mock private LedgerEntryRepository ledgerEntryRepository;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private NotificationService notificationService;
    @Mock private AdminRepository adminRepository;

    private final List<LedgerEntry> ledger = new ArrayList<>();
    private final List<Payment> payments = new ArrayList<>();
    private final Map<UUID, Bill> bills = new HashMap<>();
    private final Map<String, PaymentOrder> orders = new HashMap<>();

    private RazorpayWebhookController controller;
    private PaymentService paymentService;
    private AdvanceService advanceService;

    private final UUID societyId = UUID.randomUUID();
    private final UUID flatId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        AdvanceServiceTest.FakeLedger.wire(ledgerEntryRepository, ledger);
        when(razorpayService.verifyWebhookSignature(anyString(), eq("good"))).thenReturn(true);

        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(i -> store(i.getArgument(0)));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(i -> store(i.getArgument(0)));
        when(paymentRepository.findByRazorpayPaymentId(anyString())).thenAnswer(i -> payments.stream()
                .filter(p -> i.getArgument(0).equals(p.getRazorpayPaymentId())).findFirst());

        when(billRepository.findById(any())).thenAnswer(i -> Optional.ofNullable(bills.get(i.getArgument(0))));
        when(billRepository.findByIdForUpdate(any())).thenAnswer(i -> Optional.ofNullable(bills.get(i.getArgument(0))));
        when(billRepository.save(any(Bill.class))).thenAnswer(i -> i.getArgument(0));

        when(paymentOrderRepository.findByRazorpayOrderId(anyString()))
                .thenAnswer(i -> Optional.ofNullable(orders.get(i.getArgument(0))));
        when(paymentOrderRepository.findByRazorpayOrderIdForUpdate(anyString()))
                .thenAnswer(i -> Optional.ofNullable(orders.get(i.getArgument(0))));
        when(paymentOrderRepository.save(any(PaymentOrder.class))).thenAnswer(i -> i.getArgument(0));

        LedgerService ledgerService = new LedgerService(ledgerEntryRepository);
        advanceService = new AdvanceService(ledgerService, ledgerEntryRepository, billRepository, paymentRepository,
                AdvanceServiceTest.FakeLedger.flats(societyId));
        paymentService = new PaymentService(paymentRepository, submissionRepository, paymentOrderRepository, billRepository, ledgerService,
                org.mockito.Mockito.mock(com.apartmentledger.accounting.service.LateFeeService.class),
                residentRepository, eventPublisher, advanceService, notificationService, adminRepository);
        controller = new RazorpayWebhookController(razorpayService, paymentService, paymentRepository, paymentOrderRepository);
    }

    private Payment store(Payment p) {
        if (p.getId() == null) {
            p.setId(UUID.randomUUID());
            payments.add(p);
        }
        return p;
    }

    private Bill bill(long total, long paid, String status) {
        Bill b = new Bill();
        b.setId(UUID.randomUUID());
        b.setSocietyId(societyId);
        b.setFlatId(flatId);
        b.setAptCode("A101");
        b.setBaseAmountPaise(total);
        b.setTotalPaise(total);
        b.setAmountPaidPaise(paid);
        b.setStatus(status);
        b.setBillingMonth(java.time.LocalDate.now().withDayOfMonth(1));
        bills.put(b.getId(), b);
        return b;
    }

    private PaymentOrder order(Bill b, long amount) {
        PaymentOrder o = new PaymentOrder();
        o.setId(UUID.randomUUID());
        o.setRazorpayOrderId("order_" + UUID.randomUUID());
        o.setBillId(b.getId());
        o.setSocietyId(societyId);
        o.setFlatId(flatId);
        o.setAmountPaise(amount);
        o.setStatus("CREATED");
        orders.put(o.getRazorpayOrderId(), o);
        return o;
    }

    private static String captured(PaymentOrder o, String paymentId, long amount, String currency) {
        return "{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{"
                + "\"id\":\"" + paymentId + "\",\"order_id\":\"" + o.getRazorpayOrderId() + "\","
                + "\"amount\":" + amount + ",\"currency\":\"" + currency + "\"}}}}";
    }

    private ResponseEntity<String> deliver(String payload) {
        return controller.handleWebhook(payload, "good");
    }

    private long sum(String account, String side, String referenceType) {
        return ledger.stream()
                .filter(e -> account.equals(e.getAccountType()) && side.equals(e.getEntryType())
                        && referenceType.equals(e.getReferenceType()))
                .mapToLong(LedgerEntry::getAmountPaise).sum();
    }

    private static Resident resident(String email) {
        Resident r = new Resident();
        r.setId(UUID.randomUUID());
        r.setEmail(email);
        r.setStatus("ACTIVE");
        return r;
    }

    private static String failed(PaymentOrder o, String paymentId) {
        return "{\"event\":\"payment.failed\",\"payload\":{\"payment\":{\"entity\":{"
                + "\"id\":\"" + paymentId + "\",\"order_id\":\"" + o.getRazorpayOrderId() + "\","
                + "\"amount\":" + o.getAmountPaise() + ",\"currency\":\"INR\"}}}}";
    }

    private long total(String account, String side) {
        return ledger.stream()
                .filter(e -> account.equals(e.getAccountType()) && side.equals(e.getEntryType()))
                .mapToLong(LedgerEntry::getAmountPaise).sum();
    }

    /** No bill was posted in these tests, so every rupee banked is either cleared receivable or held credit. */
    private void assertFlatLedgerNets() {
        long bank = total("BANK", "DEBIT") - total("BANK", "CREDIT");
        long receivableCleared = total("ACCOUNTS_RECEIVABLE", "CREDIT") - total("ACCOUNTS_RECEIVABLE", "DEBIT");
        long credit = total("RESIDENT_ADVANCE", "CREDIT") - total("RESIDENT_ADVANCE", "DEBIT");
        assertEquals(bank, receivableCleared + credit, "BANK = AR cleared + RESIDENT_ADVANCE");
        assertEquals(ledger.stream().filter(e -> "DEBIT".equals(e.getEntryType())).mapToLong(LedgerEntry::getAmountPaise).sum(),
                ledger.stream().filter(e -> "CREDIT".equals(e.getEntryType())).mapToLong(LedgerEntry::getAmountPaise).sum());
    }

    @Test
    void threeCapturesOnOneOrder_onePaymentRestHeldAsCredit_nothingDropped() {
        Bill b = bill(500_000L, 0L, "PENDING");
        PaymentOrder o = order(b, 500_000L);

        for (String id : List.of("pay_a", "pay_b", "pay_c")) {
            assertEquals(200, deliver(captured(o, id, 500_000L, "INR")).getStatusCode().value());
        }

        assertEquals(1, payments.size(), "only the first capture is applied to the bill");
        assertEquals(500_000L, total("ACCOUNTS_RECEIVABLE", "CREDIT"));
        assertEquals(1_000_000L, advanceService.balance(societyId, flatId), "captures 2 and 3 are both held as credit");
        assertEquals(1_500_000L, total("BANK", "DEBIT"), "every captured rupee is banked");
        assertFlatLedgerNets();
    }

    @Test
    void aLaterCaptureDeliveredTwice_isHeldAsCreditOnce() {
        Bill b = bill(500_000L, 0L, "PENDING");
        PaymentOrder o = order(b, 500_000L);

        deliver(captured(o, "pay_first", 500_000L, "INR"));
        String second = captured(o, "pay_second", 500_000L, "INR");
        assertEquals(200, deliver(second).getStatusCode().value());
        int rows = ledger.size();
        assertEquals(200, deliver(second).getStatusCode().value());

        assertEquals(rows, ledger.size(), "the redelivery adds nothing");
        assertEquals(500_000L, advanceService.balance(societyId, flatId));
        assertFlatLedgerNets();
    }

    @Test
    void failedAfterCaptured_leavesTheOrderPaid() {
        Bill b = bill(500_000L, 0L, "PENDING");
        PaymentOrder o = order(b, 500_000L);

        deliver(captured(o, "pay_ok", 500_000L, "INR"));
        assertEquals(200, deliver(failed(o, "pay_retry")).getStatusCode().value());

        assertEquals("PAID", o.getStatus());
        assertEquals("PAID", b.getStatus());
        assertFlatLedgerNets();
    }

    @Test
    void failedOnAFreshOrder_marksItFailed() {
        Bill b = bill(500_000L, 0L, "PENDING");
        PaymentOrder o = order(b, 500_000L);

        assertEquals(200, deliver(failed(o, "pay_bad")).getStatusCode().value());

        assertEquals("FAILED", o.getStatus());
        assertTrue(ledger.isEmpty());
    }

    @Test
    void paidBill_returns200_holdsAllAsAdvance_billUnchanged() {
        Bill b = bill(500_000L, 500_000L, "PAID");
        PaymentOrder o = order(b, 500_000L);

        ResponseEntity<String> res = deliver(captured(o, "pay_1", 500_000L, "INR"));

        assertEquals(200, res.getStatusCode().value());
        assertTrue(payments.isEmpty(), "no payments row against the bill");
        assertEquals(0L, sum("ACCOUNTS_RECEIVABLE", "CREDIT", "PAYMENT"));
        assertEquals(500_000L, advanceService.balance(societyId, flatId));
        assertEquals(500_000L, sum("BANK", "DEBIT", "ADVANCE"));
        assertTrue(ledger.stream().filter(e -> "ADVANCE".equals(e.getReferenceType()))
                .allMatch(e -> o.getId().equals(e.getReferenceId())));
        assertEquals(500_000L, b.getAmountPaidPaise());
        assertEquals("PAID", b.getStatus());
        assertEquals("PAID", o.getStatus());
    }

    @Test
    void voidBill_returns200_holdsAllAsAdvance() {
        Bill b = bill(500_000L, 0L, "VOID");
        PaymentOrder o = order(b, 500_000L);

        assertEquals(200, deliver(captured(o, "pay_v", 500_000L, "INR")).getStatusCode().value());

        assertTrue(payments.isEmpty());
        assertEquals(500_000L, advanceService.balance(societyId, flatId));
        assertEquals("VOID", b.getStatus());
    }

    @Test
    void justAfterMidnightIst_onAUtcHost_thePaymentIsDatedTheIstDay() {
        TimeZone jvmZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        // 2026-12-13T00:30+05:30 is still 12 December in UTC.
        AppTime.useClock(Clock.fixed(Instant.parse("2026-12-12T19:00:00Z"), ZoneOffset.UTC));
        try {
            Bill b = bill(500_000L, 0L, "PENDING");
            PaymentOrder o = order(b, 500_000L);
            assertEquals(200, deliver(captured(o, "pay_ist", 500_000L, "INR")).getStatusCode().value());
            assertEquals(LocalDate.of(2026, 12, 13), payments.get(0).getPaymentDate());
        } finally {
            AppTime.useSystemClock();
            TimeZone.setDefault(jvmZone);
        }
    }

    @Test
    void anOverdueBill_paidOnline_becomesPartlyPaidThenPaid() {
        Bill b = bill(500_000L, 0L, "OVERDUE");
        deliver(captured(order(b, 200_000L), "pay_od1", 200_000L, "INR"));
        assertEquals("PARTIALLY_PAID", b.getStatus());
        deliver(captured(order(b, 300_000L), "pay_od2", 300_000L, "INR"));
        assertEquals("PAID", b.getStatus());
        assertEquals(500_000L, b.getAmountPaidPaise());
    }

    @Test
    void outstandingDropped_appliesWhatIsOwed_restToAdvance() {
        Bill b = bill(500_000L, 0L, "PENDING");
        PaymentOrder o = order(b, 500_000L);
        b.setAmountPaidPaise(300_000L); // admin recorded cash after the order was created
        b.setStatus("PARTIALLY_PAID");

        ResponseEntity<String> res = deliver(captured(o, "pay_2", 500_000L, "INR"));

        assertEquals(200, res.getStatusCode().value());
        assertEquals(1, payments.size());
        Payment p = payments.get(0);
        assertEquals(200_000L, p.getAmountPaise());
        assertEquals("CONFIRMED", p.getStatus());
        assertEquals("pay_2", p.getRazorpayPaymentId());
        assertEquals(200_000L, sum("BANK", "DEBIT", "PAYMENT"));
        assertEquals(200_000L, sum("ACCOUNTS_RECEIVABLE", "CREDIT", "PAYMENT"));
        assertEquals(300_000L, sum("BANK", "DEBIT", "ADVANCE"));
        assertEquals(300_000L, advanceService.balance(societyId, flatId));
        assertEquals(500_000L, b.getAmountPaidPaise());
        assertEquals("PAID", b.getStatus());
        assertEquals("PAID", o.getStatus());
    }

    @Test
    void normalPayment_deliveredTwice_recordsOnce() {
        Bill b = bill(500_000L, 0L, "PENDING");
        PaymentOrder o = order(b, 500_000L);
        String payload = captured(o, "pay_3", 500_000L, "INR");

        assertEquals(200, deliver(payload).getStatusCode().value());
        int ledgerRows = ledger.size();
        assertEquals(200, deliver(payload).getStatusCode().value());

        assertEquals(1, payments.size());
        assertEquals(ledgerRows, ledger.size());
        assertEquals(500_000L, b.getAmountPaidPaise());
        assertEquals(0L, advanceService.balance(societyId, flatId));
    }

    @Test
    void advanceOnlyPayment_deliveredTwice_recordsOnce() {
        Bill b = bill(500_000L, 500_000L, "PAID");
        PaymentOrder o = order(b, 500_000L);
        String payload = captured(o, "pay_4", 500_000L, "INR");

        deliver(payload);
        int ledgerRows = ledger.size();
        assertEquals(200, deliver(payload).getStatusCode().value());

        assertEquals(ledgerRows, ledger.size());
        assertEquals(500_000L, advanceService.balance(societyId, flatId));
    }

    @Test
    void amountMismatch_returns200_fullAmountToAdvance_adminsNotified() {
        Bill b = bill(500_000L, 0L, "PENDING");
        PaymentOrder o = order(b, 500_000L);
        Admin a1 = Admin.builder().id(UUID.randomUUID()).role("SUPER_ADMIN").status("ACTIVE").build();
        Admin a2 = Admin.builder().id(UUID.randomUUID()).role("ADMIN").status("ACTIVE").build();
        when(adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(eq(societyId), eq("ACTIVE"), any()))
                .thenReturn(List.of(a1, a2));

        ResponseEntity<String> res = deliver(captured(o, "pay_5", 450_000L, "INR"));

        assertEquals(200, res.getStatusCode().value());
        assertTrue(payments.isEmpty());
        assertEquals(450_000L, advanceService.balance(societyId, flatId));
        assertEquals(0L, b.getAmountPaidPaise());
        assertEquals("PAID", o.getStatus());
        verify(notificationService).sendNotification(eq(societyId), eq(a1.getId()), eq("ADMIN"), anyString(),
                eq("Payment needs review"), anyString(), any(), isNull());
        verify(notificationService).sendNotification(eq(societyId), eq(a2.getId()), eq("ADMIN"), anyString(),
                eq("Payment needs review"), anyString(), any(), isNull());

        // A repeat delivery must not double the advance.
        deliver(captured(o, "pay_5", 450_000L, "INR"));
        assertEquals(450_000L, advanceService.balance(societyId, flatId));
    }

    @Test
    void wrongCurrency_returns200_fullAmountToAdvance() {
        Bill b = bill(500_000L, 0L, "PENDING");
        PaymentOrder o = order(b, 500_000L);

        ResponseEntity<String> res = deliver(captured(o, "pay_6", 500_000L, "USD"));

        assertEquals(200, res.getStatusCode().value());
        assertTrue(payments.isEmpty());
        assertEquals(500_000L, advanceService.balance(societyId, flatId));
        assertEquals("PENDING", b.getStatus());
    }

    @Test
    void invalidSignature_stillReturns400() {
        Bill b = bill(500_000L, 0L, "PENDING");
        PaymentOrder o = order(b, 500_000L);

        assertEquals(400, controller.handleWebhook(captured(o, "pay_7", 500_000L, "INR"), "bad").getStatusCode().value());
        assertTrue(ledger.isEmpty());
    }

    @Test
    void onlinePayment_publishesEventToEveryActiveResident() {
        Bill b = bill(500_000L, 0L, "PENDING");
        PaymentOrder o = order(b, 500_000L);
        Resident r1 = resident("one@example.com");
        Resident r2 = resident("two@example.com");
        when(residentRepository.findByFlatIdAndStatus(flatId, "ACTIVE")).thenReturn(List.of(r1, r2));

        deliver(captured(o, "pay_8", 500_000L, "INR"));

        ArgumentCaptor<Object> events = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, times(2)).publishEvent(events.capture());
        List<PaymentReceivedEvent> received = events.getAllValues().stream()
                .map(PaymentReceivedEvent.class::cast).toList();
        assertEquals(List.of(r1.getId(), r2.getId()), received.stream().map(PaymentReceivedEvent::residentId).toList());
        assertTrue(received.stream().allMatch(e -> e.amountPaise() == 500_000L
                && payments.get(0).getId().equals(e.paymentId())));
    }

    @Test
    void offlinePayment_locksBill_andUsesTypedErrors() {
        Bill b = bill(500_000L, 0L, "PENDING");
        RecordPaymentRequest req = new RecordPaymentRequest();
        req.setSocietyId(societyId);
        req.setBillId(b.getId());
        req.setAmountPaise(100_000L);
        req.setPaymentMethod("CASH");
        req.setPaymentDate(LocalDate.now());

        paymentService.recordOfflinePayment(req, UUID.randomUUID());
        verify(billRepository).findByIdForUpdate(b.getId());
        verify(billRepository, never()).findById(b.getId());

        RecordPaymentRequest otherSociety = new RecordPaymentRequest();
        otherSociety.setSocietyId(UUID.randomUUID());
        otherSociety.setBillId(b.getId());
        assertThrows(ForbiddenException.class, () -> paymentService.recordOfflinePayment(otherSociety, UUID.randomUUID()));

        RecordPaymentRequest missing = new RecordPaymentRequest();
        missing.setSocietyId(societyId);
        missing.setBillId(UUID.randomUUID());
        assertThrows(ResourceNotFoundException.class, () -> paymentService.recordOfflinePayment(missing, UUID.randomUUID()));
    }
}
