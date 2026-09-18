package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.accounting.service.PaymentService;
import com.apartmentledger.accounting.service.RazorpayService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/webhooks/razorpay")
@RequiredArgsConstructor
@Slf4j
public class RazorpayWebhookController {

    private final RazorpayService razorpayService;
    private final PaymentService paymentService;
    private final PaymentRepository paymentRepository;

    @PostMapping
    public ResponseEntity<String> handleWebhook(
            @RequestBody String payload,
            @RequestHeader("X-Razorpay-Signature") String signature) {

        if (!razorpayService.verifyWebhookSignature(payload, signature)) {
            log.error("Invalid signature for Razorpay webhook");
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Invalid signature");
        }

        try {
            JSONObject jsonPayload = new JSONObject(payload);
            String event = jsonPayload.getString("event");

            if ("payment.captured".equals(event)) {
                JSONObject paymentEntity = jsonPayload.getJSONObject("payload")
                        .getJSONObject("payment")
                        .getJSONObject("entity");

                String rzpPaymentId = paymentEntity.getString("id");
                String rzpOrderId = paymentEntity.getString("order_id");
                long amountInPaise = paymentEntity.getLong("amount");
                String receipt = paymentEntity.optString("receipt"); // This is our billId

                // Idempotency check: skip if this payment was already processed (BS-03)
                if (paymentRepository.findByRazorpayPaymentId(rzpPaymentId).isPresent()) {
                    log.info("Duplicate webhook for razorpay_payment_id={}, skipping", rzpPaymentId);
                    return ResponseEntity.ok("OK");
                }

                if (receipt != null && !receipt.isEmpty()) {
                    UUID billId = UUID.fromString(receipt);
                    
                    paymentService.recordPayment(
                            billId,
                            BigDecimal.valueOf(amountInPaise),
                            "ONLINE",
                            rzpPaymentId,
                            LocalDate.now(),
                            rzpOrderId,
                            rzpPaymentId
                    );
                    
                    log.info("Successfully processed Razorpay payment {} for bill {}", rzpPaymentId, billId);
                }
            }
            return ResponseEntity.ok("OK");
        } catch (Exception e) {
            log.error("Error processing Razorpay webhook", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Error processing webhook");
        }
    }
}

