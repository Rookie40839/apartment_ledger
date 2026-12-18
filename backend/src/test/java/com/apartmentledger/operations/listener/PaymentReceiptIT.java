package com.apartmentledger.operations.listener;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static com.apartmentledger.config.rls.TestScopes.asTenant;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import com.apartmentledger.accounting.dto.RecordPaymentRequest;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.entity.PaymentOrder;
import com.apartmentledger.accounting.repository.PaymentOrderRepository;
import com.apartmentledger.accounting.service.PaymentService;
import com.apartmentledger.operations.service.EmailAttachment;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.operations.email.EmailSender;
import com.apartmentledger.support.Mail;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FX3: payment notifications run only after the payment commits. A rolled-back payment must not
 * notify anyone; a committed one gets its receipt.
 */
@SpringBootTest
@Import(ItFixtures.class)
class PaymentReceiptIT extends PostgresRedisIT {

    @Autowired private PaymentService paymentService;
    @Autowired private ItFixtures fixtures;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PaymentOrderRepository paymentOrderRepository;
    @MockBean private EmailSender emailSender;

    @Test
    void aRolledBackPaymentNotifiesNobody() {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 300_000L, LocalDate.of(2026, 5, 1));

        asTenant(t.id(), () -> transactionTemplate.execute(status -> {
            paymentService.recordOfflinePayment(offline(t, bill, 100_000L), t.admin().getId());
            status.setRollbackOnly();
            return null;
        }));

        verify(emailSender, after(3000).never()).send(Mail.mail(null, null, null));
        verify(emailSender, never()).send(Mail.attached(null, null));
        assertEquals(0, notifications(t), "no in-app notification for money that was never recorded");
    }

    @Test
    void aCommittedPaymentEmailsItsReceiptAndKeepsTheInAppBodyPlain() {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 300_000L, LocalDate.of(2026, 5, 1));

        Payment payment = asTenant(t.id(),
                () -> paymentService.recordOfflinePayment(offline(t, bill, 100_000L), t.admin().getId()));

        ArgumentCaptor<com.apartmentledger.operations.email.EmailMessage> mail =
                ArgumentCaptor.forClass(com.apartmentledger.operations.email.EmailMessage.class);
        verify(emailSender, timeout(10_000)).send(Mail.attached(t.resident().getEmail(), "Payment Received"));
        verify(emailSender, org.mockito.Mockito.atLeastOnce()).send(mail.capture());
        var receipt = mail.getAllValues().stream().filter(m -> !m.attachments().isEmpty()).findFirst().orElseThrow();
        assertEquals(com.apartmentledger.operations.email.EmailCategory.NORMAL, receipt.category());
        EmailAttachment pdf = receipt.attachments().get(0);
        String htmlText = receipt.html();
        assertEquals("application/pdf", pdf.contentType());
        assertEquals("receipt-" + payment.getId() + ".pdf", pdf.filename());
        assertTrue(new String(pdf.data(), 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF"), "a real PDF");
        assertFalse(htmlText.contains("amazonaws.com"), "no presigned S3 link that dies after 15 minutes");

        String body = lastBody(t);
        assertFalse(body.contains("<") || body.contains(">"), "in-app body is plain text: " + body);
        assertEquals("/resident/payments/" + payment.getId() + "/receipt", lastLink(t));
    }

    @Test
    void aPaymentHeldWhollyAsCreditSaysSoWithoutAReceipt() {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 300_000L, LocalDate.of(2026, 5, 1));
        asSystem(() -> jdbc.update("UPDATE bills SET amount_paid_paise = total_paise, status = 'PAID' WHERE id = ?",
                bill.getId()));
        PaymentOrder order = new PaymentOrder();
        order.setRazorpayOrderId("order_" + UUID.randomUUID());
        order.setBillId(bill.getId());
        order.setSocietyId(t.id());
        order.setFlatId(t.flat().getId());
        order.setAmountPaise(300_000L);
        asSystem(() -> paymentOrderRepository.save(order));

        asSystem(() -> paymentService.handleCapturedPayment(order.getRazorpayOrderId(),
                "pay_" + UUID.randomUUID(), 300_000L, "INR"));

        verify(emailSender, timeout(10_000)).send(Mail.mail(t.resident().getEmail(), "Payment held as credit", null));
        verify(emailSender, never()).send(Mail.attached(null, null));
        String body = lastBody(t);
        assertTrue(body.contains("held as credit"), body);
        assertFalse(body.contains("<"), body);
    }

    private static RecordPaymentRequest offline(Tenant t, Bill bill, long paise) {
        RecordPaymentRequest r = new RecordPaymentRequest();
        r.setSocietyId(t.id());
        r.setBillId(bill.getId());
        r.setAmountPaise(paise);
        r.setPaymentMethod("CASH");
        r.setPaymentDate(AppTime.today());
        r.setReferenceId("CASH-1");
        return r;
    }

    private String lastBody(Tenant t) {
        return asSystem(() -> jdbc.queryForObject(
                "SELECT body FROM notifications WHERE user_id = ? ORDER BY created_at DESC LIMIT 1",
                String.class, t.resident().getId()));
    }

    private String lastLink(Tenant t) {
        return asSystem(() -> jdbc.queryForObject(
                "SELECT link FROM notifications WHERE user_id = ? ORDER BY created_at DESC LIMIT 1",
                String.class, t.resident().getId()));
    }

    private int notifications(Tenant t) {
        return asSystem(() -> jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE user_id = ?", Integer.class, t.resident().getId()));
    }
}
