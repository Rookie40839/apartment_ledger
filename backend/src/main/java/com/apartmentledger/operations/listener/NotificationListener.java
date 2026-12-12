package com.apartmentledger.operations.listener;

import com.apartmentledger.accounting.event.BillGeneratedEvent;
import com.apartmentledger.accounting.event.PaymentReceivedEvent;
import com.apartmentledger.operations.service.NotificationService;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.service.PdfReceiptService;
import com.apartmentledger.config.rls.TenantContext;
import com.apartmentledger.operations.service.S3StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationListener {

    private final NotificationService notificationService;
    private final PdfReceiptService pdfReceiptService;
    private final S3StorageService s3StorageService;
    private final PaymentRepository paymentRepository;
    private final BillRepository billRepository;

    @Async
    @EventListener
    public void handleBillGeneratedEvent(BillGeneratedEvent event) {
        TenantContext.setTenantId(event.societyId().toString());
        try {
            String title = "New Bill Generated";
            String body = String.format("A new bill of Rs. %.2f has been generated for month %s.", 
                    event.amountPaise() / 100.0, event.billingMonth());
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
    @EventListener
    public void handlePaymentReceivedEvent(PaymentReceivedEvent event) {
        TenantContext.setTenantId(event.societyId().toString());
        try {
            String title = "Payment Received";
            String body = String.format("Your payment of Rs. %.2f (Ref: %s) has been received.", 
                    event.amountPaise() / 100.0, event.referenceNumber());
            // No payment id: the whole amount was held as advance credit, so there is no payments
            // row to receipt or link to. Point at the dues screen, which shows the credit.
            String link = event.paymentId() != null ? "/resident/payments/" + event.paymentId() : "/resident/dues";

            // Generate and upload PDF receipt
            if (event.paymentId() != null) {
                try {
                    Optional<Payment> paymentOpt = paymentRepository.findById(event.paymentId());
                    if (paymentOpt.isPresent()) {
                        Payment payment = paymentOpt.get();
                        Optional<Bill> billOpt = billRepository.findById(payment.getBillId());
                        byte[] pdfBytes = pdfReceiptService.generateReceipt(payment, billOpt.orElse(null));
                    
                        String s3Key = "receipts/" + event.societyId() + "/" + payment.getId() + ".pdf";
                        s3StorageService.uploadFile(s3Key, pdfBytes, "application/pdf");
                    
                        String downloadUrl = s3StorageService.generateDownloadPresignedUrl(s3Key);
                        body += "<br/><br/><a href='" + downloadUrl + "'>Download PDF Receipt</a>";
                    }
                } catch (Exception e) {
                    log.error("Failed to generate or upload PDF receipt for payment {}", event.paymentId(), e);
                }
            }

            notificationService.sendNotification(
                    event.societyId(),
                    event.residentId(),
                    "RESIDENT",
                    "PAYMENT_RECEIVED",
                    title,
                    body,
                    link,
                    event.residentEmail()
            );
            log.info("Handled PaymentReceivedEvent for resident {}", event.residentId());
        } finally {
            TenantContext.clear();
        }
    }
}
