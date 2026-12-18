package com.apartmentledger.operations.listener;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.event.BillGeneratedEvent;
import com.apartmentledger.accounting.event.PaymentReceivedEvent;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.accounting.service.PdfReceiptService;
import com.apartmentledger.config.rls.TenantContext;
import com.apartmentledger.operations.service.EmailAttachment;
import com.apartmentledger.operations.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.HtmlUtils;

import java.util.Optional;

/**
 * Tells residents about bills and payments. Both handlers run only after the publishing
 * transaction commits (every publisher is a @Transactional service method), so a rolled-back
 * bill or payment never notifies anyone, and the payment row is always there to receipt.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationListener {

    private final NotificationService notificationService;
    private final PdfReceiptService pdfReceiptService;
    private final PaymentRepository paymentRepository;
    private final BillRepository billRepository;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleBillGeneratedEvent(BillGeneratedEvent event) {
        TenantContext.setTenantId(event.societyId().toString());
        try {
            boolean special = "SPECIAL_CHARGE".equals(event.billType());
            String title = special ? "New special charge" : "New Bill Generated";
            String body = special
                    ? String.format("A special charge of %s has been added: %s.", rupees(event.amountPaise()), event.description())
                    : String.format("A new bill of %s has been generated for month %s.",
                            rupees(event.amountPaise()), event.billingMonth());
            String link = "/resident/bills/" + event.billId();

            notificationService.sendNotification(
                    event.societyId(),
                    event.residentId(),
                    "RESIDENT",
                    "BILL_GENERATED",
                    title,
                    body,
                    link,
                    event.residentEmail()
            );
            log.info("Handled BillGeneratedEvent for resident {}", event.residentId());
        } finally {
            TenantContext.clear();
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handlePaymentReceivedEvent(PaymentReceivedEvent event) {
        TenantContext.setTenantId(event.societyId().toString());
        try {
            String reference = event.referenceNumber() == null || event.referenceNumber().isBlank()
                    ? "" : " (Ref: " + event.referenceNumber() + ")";
            String amount = rupees(event.amountPaise());

            if (event.paymentId() == null) {
                // The whole amount went to the flat's credit: there is no payments row to receipt.
                String title = "Payment held as credit";
                // L2: also the part of a confirmed UTR that went to credit (an extra, or a bill paid meanwhile).
                String body = amount + " of your payment" + reference + " is held as credit for your flat. "
                        + "It pays your bills, oldest first, including bills that come later.";
                notificationService.sendNotification(event.societyId(), event.residentId(), "RESIDENT",
                        "PAYMENT_RECEIVED", title, body, "/resident/dues", event.residentEmail());
                log.info("Handled PaymentReceivedEvent (credit only) for resident {}", event.residentId());
                return;
            }

            String title = "Payment Received";
            String body = "Your payment of " + amount + reference + " has been received. "
                    + "Open this notification to view your receipt.";
            String link = "/resident/payments/" + event.paymentId() + "/receipt";
            String emailHtml = "<html><body><h3>" + title + "</h3><p>"
                    + HtmlUtils.htmlEscape("Your payment of " + amount + reference + " has been received.")
                    + "</p><p>Your receipt is attached. You can also open it any time in the ApartmentLedger app"
                    + " under Payments.</p></body></html>";

            notificationService.sendNotification(event.societyId(), event.residentId(), "RESIDENT",
                    "PAYMENT_RECEIVED", title, body, link, event.residentEmail(), emailHtml,
                    receipt(event).orElse(null));
            log.info("Handled PaymentReceivedEvent for resident {}", event.residentId());
        } finally {
            TenantContext.clear();
        }
    }

    /** The receipt PDF, or empty if it cannot be made: the notification still goes out. */
    private Optional<EmailAttachment> receipt(PaymentReceivedEvent event) {
        try {
            Optional<Payment> payment = paymentRepository.findById(event.paymentId());
            if (payment.isEmpty()) {
                log.error("Payment {} not found after commit; sending the notification without a receipt",
                        event.paymentId());
                return Optional.empty();
            }
            Bill bill = billRepository.findById(payment.get().getBillId()).orElse(null);
            byte[] pdf = pdfReceiptService.generateReceipt(payment.get(), bill);
            return Optional.of(new EmailAttachment("receipt-" + event.paymentId() + ".pdf", "application/pdf", pdf));
        } catch (Exception e) {
            log.error("Failed to generate the PDF receipt for payment {}", event.paymentId(), e);
            return Optional.empty();
        }
    }

    private static String rupees(long paise) {
        return String.format("Rs. %d.%02d", paise / 100, Math.abs(paise % 100));
    }
}
