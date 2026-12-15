package com.apartmentledger.accounting.service;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static com.apartmentledger.config.rls.TestScopes.asTenant;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.PaymentOrder;
import com.apartmentledger.accounting.repository.PaymentOrderRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * FX2 on real PostgreSQL: a second capture on one order that can still go to the bill, and two
 * refunds racing on one flat's credit. Both need the real unique indexes and row locks.
 */
@SpringBootTest(properties = "app.payments.razorpay.enabled=true")
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class RazorpayIntegrityIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private AdvanceService advanceService;
    @Autowired private PaymentOrderRepository paymentOrderRepository;
    @Autowired private JdbcTemplate jdbc;
    @Value("${app.razorpay.webhook-secret}") private String webhookSecret;

    @Test
    void aSecondCaptureOnAPartPaidBillIsAcknowledgedAndRecorded() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 300_000L, LocalDate.of(2026, 4, 1));
        PaymentOrder order = order(t, bill, 300_000L);

        assertEquals(200, deliver(captured(order.getRazorpayOrderId(), "pay_" + UUID.randomUUID(), 300_000L)));
        // A late fee lands after the first capture, so the bill owes 500 again.
        asSystem(() -> jdbc.update(
                "UPDATE bills SET total_paise = 350000, status = 'PARTIALLY_PAID' WHERE id = ?", bill.getId()));

        assertEquals(200, deliver(captured(order.getRazorpayOrderId(), "pay_" + UUID.randomUUID(), 300_000L)),
                "a 500 here makes Razorpay retry forever");

        Bill after = fixtures.reload(bill);
        assertEquals(350_000L, after.getAmountPaidPaise());
        assertEquals("PAID", after.getStatus());
        assertEquals(2, count("SELECT COUNT(*) FROM payments WHERE razorpay_order_id = ?", order.getRazorpayOrderId()));
        assertEquals(600_000L, ledgerSum(t.id(), "BANK", "DEBIT"), "both captures are banked");
        assertEquals(350_000L, ledgerSum(t.id(), "ACCOUNTS_RECEIVABLE", "CREDIT"));
        assertEquals(250_000L, ledgerSum(t.id(), "RESIDENT_ADVANCE", "CREDIT"));
        assertEquals(ledgerSum(t.id(), "BANK", "DEBIT"),
                ledgerSum(t.id(), "ACCOUNTS_RECEIVABLE", "CREDIT") + ledgerSum(t.id(), "RESIDENT_ADVANCE", "CREDIT"));
    }

    @Test
    void twoRefundsRacingOnOneFlatNeverOverdrawItsCredit() throws Exception {
        Tenant t = fixtures.tenant();
        asTenant(t.id(), () -> {
            advanceService.recordAdvance(t.id(), t.flat().getId(), t.resident().getAptCode(), 100_000L,
                    "ADVANCE", null, "credit for the race", null);
            return null;
        });

        // Each refund alone fits (600 <= 1,000); together they would overdraw by 200.
        int n = 2;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        List<Throwable> errors = new ArrayList<>();
        int ok = 0;
        try {
            CountDownLatch ready = new CountDownLatch(n);
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Throwable>> futures = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    try {
                        asTenant(t.id(), () -> {
                            advanceService.recordRefund(t.id(), t.flat().getId(), 60_000L, "race", t.admin().getId());
                            return null;
                        });
                        return null;
                    } catch (Throwable e) {
                        return e;
                    }
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            for (Future<Throwable> f : futures) {
                Throwable e = f.get(60, TimeUnit.SECONDS);
                if (e == null) ok++; else errors.add(e);
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, ok, "exactly one refund may succeed: " + errors);
        assertEquals(1, errors.size());
        assertInstanceOf(BadRequestException.class, errors.get(0), "the loser sees the reduced balance");
        assertEquals(40_000L, asTenant(t.id(), () -> advanceService.balance(t.id(), t.flat().getId())));
        assertEquals(60_000L, ledgerSum(t.id(), "BANK", "CREDIT"));
        assertEquals(60_000L, ledgerSum(t.id(), "RESIDENT_ADVANCE", "DEBIT"));
    }

    // --- helpers ---

    private int deliver(String payload) throws Exception {
        return mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Razorpay-Signature", sign(payload))
                        .content(payload))
                .andReturn().getResponse().getStatus();
    }

    private String sign(String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }

    private static String captured(String orderId, String paymentId, long paise) {
        return """
                {"event":"payment.captured","payload":{"payment":{"entity":\
                {"id":"%s","order_id":"%s","amount":%d,"currency":"INR","status":"captured"}}}}"""
                .formatted(paymentId, orderId, paise);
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

    private int count(String sql, Object arg) {
        return asSystem(() -> jdbc.queryForObject(sql, Integer.class, arg));
    }

    private long ledgerSum(UUID societyId, String account, String side) {
        return asSystem(() -> jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount_paise), 0) FROM ledger_entries "
                        + "WHERE society_id = ? AND account_type = ? AND entry_type = ?",
                Long.class, societyId, account, side));
    }
}
