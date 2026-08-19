package com.apartmentledger.accounting.controller;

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

    @PostMapping
    public ResponseEntity<String> handleWebhook(
            @RequestBody String payload,
            @RequestHeader("X-Razorpay-Signature") String signature) {

        if (!razorpayService.verifyWebhookSignature(payload, signature)) {
            log.error("Invalid signature for Razorpay webhook");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Invalid signature");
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

                if (receipt != null && !receipt.isEmpty()) {
                    UUID billId = UUID.fromString(receipt);
                    
                    // In a real system, verify idempotency using rzpPaymentId
                    // Call PaymentService to record the successful payment
                    paymentService.recordPayment(
                            billId,
                            BigDecimal.valueOf(amountInPaise),
                            "RAZORPAY_ONLINE",
                            rzpPaymentId,
                            LocalDate.now()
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
