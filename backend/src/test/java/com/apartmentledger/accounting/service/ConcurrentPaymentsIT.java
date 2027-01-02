package com.apartmentledger.accounting.service;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static com.apartmentledger.config.rls.TestScopes.asTenant;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.apartmentledger.accounting.dto.RecordPaymentRequest;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.PaymentOrder;
import com.apartmentledger.accounting.repository.PaymentOrderRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Two payments racing on one bill (F2). The bill row lock must serialise them, so the bill is never
 * paid past its total and the ledger agrees with the bill. Runs on real PostgreSQL: a mocked
 * repository cannot show a lost update.
 */
@SpringBootTest
@Import(ItFixtures.class)
class ConcurrentPaymentsIT extends PostgresRedisIT {

    private static final LocalDate MONTH = LocalDate.of(2026, 1, 1);

    @Autowired private PaymentService paymentService;
    @Autowired private PaymentOrderRepository paymentOrderRepository;
    @Autowired private ItFixtures fixtures;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void offlinePaymentsRacingOnOneBillNeverOverpayIt() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 300_000L, MONTH);

        // Each alone fits (2,000 <= 3,000 owed); together they would overpay by 1,000.
        List<Outcome> outcomes = race(2, i -> asTenant(t.id(),
                () -> paymentService.recordOfflinePayment(offline(t, bill, 200_000L, "REF-" + i), t.admin().getId())));

        long ok = outcomes.stream().filter(o -> o.error == null).count();
        assertEquals(1, ok, "exactly one payment may be accepted: " + outcomes);
        Throwable rejected = outcomes.stream().filter(o -> o.error != null).findFirst().orElseThrow().error;
        assertInstanceOf(BadRequestException.class, rejected, "the loser sees the new outstanding amount");

        Bill after = fixtures.reload(bill);
        assertEquals(200_000L, after.getAmountPaidPaise());
        assertEquals("PARTIALLY_PAID", after.getStatus());
        assertEquals(200_000L, ledgerSum(t.id(), "ACCOUNTS_RECEIVABLE", "CREDIT"));
        assertEquals(200_000L, ledgerSum(t.id(), "BANK", "DEBIT"));
        assertEquals(1, confirmedPayments(bill.getId()));
    }

    @Test
    void onlineCapturesRacingOnOneBillApplyOnlyWhatIsOwedAndHoldTheRest() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 300_000L, MONTH);
        // The resident opened two checkouts and paid both. Captured money is never rejected.
        PaymentOrder first = order(t, bill, 200_000L);
        PaymentOrder second = order(t, bill, 200_000L);
        List<PaymentOrder> orders = List.of(first, second);

        List<Outcome> outcomes = race(2, i -> {
            PaymentOrder o = orders.get(i);
            asSystem(() -> paymentService.handleCapturedPayment(
                    o.getRazorpayOrderId(), "pay_race_" + i + "_" + o.getId(), 200_000L, "INR"));
            return null;
        });
        outcomes.forEach(o -> assertEquals(null, o.error, "a captured payment must never fail: " + o));

        Bill after = fixtures.reload(bill);
        assertEquals(300_000L, after.getAmountPaidPaise(), "the bill is paid exactly, never past its total");
        assertEquals("PAID", after.getStatus());
        assertEquals(300_000L, ledgerSum(t.id(), "ACCOUNTS_RECEIVABLE", "CREDIT"));
        assertEquals(100_000L, ledgerSum(t.id(), "RESIDENT_ADVANCE", "CREDIT"), "the excess is held as credit");
        assertEquals(400_000L, ledgerSum(t.id(), "BANK", "DEBIT"), "all the money taken reaches the bank account");
    }

    // --- helpers ---

    private record Outcome(int index, Object value, Throwable error) {}

    private interface Task {
        Object run(int index) throws Exception;
    }

    /** Starts every task at the same instant, so they really contend for the bill lock. */
    private static List<Outcome> race(int n, Task task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(n);
        try {
            CountDownLatch ready = new CountDownLatch(n);
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Outcome>> futures = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                final int index = i;
                Callable<Outcome> c = () -> {
                    ready.countDown();
                    go.await();
                    try {
                        return new Outcome(index, task.run(index), null);
                    } catch (Throwable e) {
                        return new Outcome(index, null, e);
                    }
                };
                futures.add(pool.submit(c));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            List<Outcome> results = new ArrayList<>();
            for (Future<Outcome> f : futures) {
                results.add(f.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private static RecordPaymentRequest offline(Tenant t, Bill bill, long paise, String ref) {
        RecordPaymentRequest r = new RecordPaymentRequest();
        r.setSocietyId(t.id());
        r.setBillId(bill.getId());
        r.setAmountPaise(paise);
        r.setPaymentMethod("CHEQUE");
        r.setPaymentDate(LocalDate.now(com.apartmentledger.common.AppTime.ZONE));
        r.setReferenceId(ref);
        return r;
    }

    private PaymentOrder order(Tenant t, Bill bill, long paise) {
        PaymentOrder o = new PaymentOrder();
        o.setRazorpayOrderId("order_" + UUID.randomUUID());
        o.setBillId(bill.getId());
        o.setSocietyId(t.id());
        o.setFlatId(t.flat().getId());
        o.setAmountPaise(paise);
        return asSystem(() -> paymentOrderRepository.save(o));
    }

    private long ledgerSum(UUID societyId, String account, String side) {
        return asSystem(() -> jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount_paise), 0) FROM ledger_entries "
                        + "WHERE society_id = ? AND account_type = ? AND entry_type = ?",
                Long.class, societyId, account, side));
    }

    private int confirmedPayments(UUID billId) {
        return asSystem(() -> jdbc.queryForObject(
                "SELECT COUNT(*) FROM payments WHERE bill_id = ? AND status = 'CONFIRMED'", Integer.class, billId));
    }
}
