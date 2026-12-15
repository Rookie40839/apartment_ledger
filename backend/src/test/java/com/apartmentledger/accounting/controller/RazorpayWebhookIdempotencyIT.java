package com.apartmentledger.accounting.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.PaymentOrder;
import com.apartmentledger.accounting.repository.PaymentOrderRepository;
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
 * Razorpay redelivers a webhook until it gets a 2xx, sometimes several copies at once. Every copy
 * must be answered 200 and the money recorded exactly once: one payments row, one ledger pair.
 */
@SpringBootTest(properties = "app.payments.razorpay.enabled=true")
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class RazorpayWebhookIdempotencyIT extends PostgresRedisIT {

    private static final String URL = "/api/v1/webhooks/razorpay";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private PaymentOrderRepository paymentOrderRepository;
    @Autowired private JdbcTemplate jdbc;
    @Value("${app.razorpay.webhook-secret}") private String webhookSecret;

    @Test
    void aCapturedEventDeliveredTwiceIsRecordedOnce() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 300_000L, LocalDate.of(2026, 3, 1));
        PaymentOrder order = order(t, bill, 300_000L);
        String payload = captured(order.getRazorpayOrderId(), "pay_" + UUID.randomUUID(), 300_000L, "INR");

        assertEquals(200, deliver(payload));
        assertEquals(200, deliver(payload), "a retry must be acknowledged, or Razorpay keeps retrying");

        assertRecordedOnce(t, bill, order, 300_000L);
    }

    @Test
    void concurrentCopiesOfOneEventAreRecordedOnce() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 300_000L, LocalDate.of(2026, 3, 1));
        PaymentOrder order = order(t, bill, 300_000L);
        String payload = captured(order.getRazorpayOrderId(), "pay_" + UUID.randomUUID(), 300_000L, "INR");

        int copies = 4;
        ExecutorService pool = Executors.newFixedThreadPool(copies);
        try {
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < copies; i++) {
                results.add(pool.submit(() -> {
                    go.await();
                    return deliver(payload);
                }));
            }
            go.countDown();
            for (Future<Integer> r : results) {
                assertEquals(200, r.get(60, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }

        assertRecordedOnce(t, bill, order, 300_000L);
    }

    @Test
    void aMismatchedCaptureRedeliveredIsHeldAsCreditOnce() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 300_000L, LocalDate.of(2026, 3, 1));
        PaymentOrder order = order(t, bill, 300_000L);
        // The order asked for 3,000 but 2,500 was captured: held as credit for review, not applied.
        String payload = captured(order.getRazorpayOrderId(), "pay_" + UUID.randomUUID(), 250_000L, "INR");

        assertEquals(200, deliver(payload));
        assertEquals(200, deliver(payload));

        assertEquals(250_000L, ledgerSum(t.id(), "RESIDENT_ADVANCE", "CREDIT"), "credit recorded once");
        assertEquals(250_000L, ledgerSum(t.id(), "BANK", "DEBIT"));
        assertEquals(0L, fixtures.reload(bill).getAmountPaidPaise());
        assertEquals("PAID", orderStatus(order));
    }

    // --- helpers ---

    private void assertRecordedOnce(Tenant t, Bill bill, PaymentOrder order, long paise) {
        Bill after = fixtures.reload(bill);
        assertEquals(paise, after.getAmountPaidPaise());
        assertEquals("PAID", after.getStatus());
        assertEquals(1, asSystem(() -> jdbc.queryForObject(
                "SELECT COUNT(*) FROM payments WHERE razorpay_order_id = ?", Integer.class, order.getRazorpayOrderId())));
        assertEquals(paise, ledgerSum(t.id(), "ACCOUNTS_RECEIVABLE", "CREDIT"));
        assertEquals(paise, ledgerSum(t.id(), "BANK", "DEBIT"));
        assertEquals(0L, ledgerSum(t.id(), "RESIDENT_ADVANCE", "CREDIT"));
        assertEquals("PAID", orderStatus(order));
    }

    private int deliver(String payload) throws Exception {
        return mockMvc.perform(post(URL)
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

    private static String captured(String orderId, String paymentId, long paise, String currency) {
        return """
                {"event":"payment.captured","payload":{"payment":{"entity":\
                {"id":"%s","order_id":"%s","amount":%d,"currency":"%s","status":"captured"}}}}"""
                .formatted(paymentId, orderId, paise, currency);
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

    private String orderStatus(PaymentOrder order) {
        return asSystem(() -> jdbc.queryForObject(
                "SELECT status FROM payment_orders WHERE id = ?", String.class, order.getId()));
    }

    private long ledgerSum(UUID societyId, String account, String side) {
        return asSystem(() -> jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount_paise), 0) FROM ledger_entries "
                        + "WHERE society_id = ? AND account_type = ? AND entry_type = ?",
                Long.class, societyId, account, side));
    }
}
