package com.apartmentledger.accounting.controller;

import com.apartmentledger.config.rls.SystemScope;

import com.apartmentledger.accounting.entity.PaymentOrder;
import com.apartmentledger.accounting.repository.PaymentOrderRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.accounting.service.PaymentService;
import com.apartmentledger.accounting.service.RazorpayService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name = "app.payments.razorpay.enabled", havingValue = "true")
@RequestMapping(value = {"/api/v1/webhooks/razorpay", "/api/webhooks/razorpay"}, produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@Slf4j
public class RazorpayWebhookController {

    private final RazorpayService razorpayService;
    private final PaymentService paymentService;
    private final PaymentRepository paymentRepository;
    private final PaymentOrderRepository paymentOrderRepository;

    @PostMapping
    @SystemScope
    public ResponseEntity<String> handleWebhook(
            @RequestBody String payload,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature) {

        if (signature == null || signature.isBlank() || !razorpayService.verifyWebhookSignature(payload, signature)) {
            log.error("Invalid or missing signature for Razorpay webhook");
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Invalid signature");
        }

        try {
            JSONObject jsonPayload = new JSONObject(payload);
            String event = jsonPayload.optString("event", "");
            if (event.isBlank()) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Missing event");
            }

            if (!"payment.captured".equals(event) && !"payment.failed".equals(event)) {
                return ResponseEntity.ok("OK");
            }

            JSONObject paymentEntity = jsonPayload.getJSONObject("payload")
                    .getJSONObject("payment")
                    .getJSONObject("entity");

            String rzpPaymentId = paymentEntity.getString("id");
            String rzpOrderId = paymentEntity.getString("order_id");

            PaymentOrder order = paymentOrderRepository.findByRazorpayOrderId(rzpOrderId).orElse(null);
            if (order == null) {
                log.error("Unknown Razorpay order_id={} for payment_id={} event={}", rzpOrderId, rzpPaymentId, event);
                return ResponseEntity.ok("OK");
            }

            if ("payment.failed".equals(event)) {
                paymentService.handleFailedPayment(rzpOrderId, rzpPaymentId);
                return ResponseEntity.ok("OK");
            }

            // payment.captured: the money is taken. From here on, never answer 4xx, or Razorpay
            // retries forever and the payment is never recorded. Mismatches go to advance for review.
            long amountInPaise = paymentEntity.optLong("amount", 0L);
            String currency = paymentEntity.optString("currency", "");
            try {
                paymentService.handleCapturedPayment(rzpOrderId, rzpPaymentId, amountInPaise, currency);
            } catch (DataIntegrityViolationException dive) {
                if (paymentRepository.findByRazorpayPaymentId(rzpPaymentId).isPresent()) {
                    log.info("Concurrent duplicate webhook for razorpay_payment_id={}, returning OK", rzpPaymentId);
                    return ResponseEntity.ok("OK");
                }
                throw dive;
            }

            log.info("Processed Razorpay payment {} for bill {} (order {})", rzpPaymentId, order.getBillId(), rzpOrderId);
            return ResponseEntity.ok("OK");
        } catch (Exception e) {
            log.error("Error processing Razorpay webhook", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Error processing webhook");
        }
    }
}
