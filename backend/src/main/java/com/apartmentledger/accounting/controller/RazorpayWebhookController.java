package com.apartmentledger.accounting.controller;

import com.apartmentledger.config.rls.SystemScope;

import com.apartmentledger.accounting.entity.PaymentOrder;
import com.apartmentledger.accounting.repository.PaymentOrderRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.accounting.service.PaymentService;
import com.apartmentledger.accounting.service.RazorpayService;
import com.apartmentledger.common.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@RestController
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
                order.setStatus("FAILED");
                paymentOrderRepository.save(order);
                log.info("Marked order {} as FAILED for payment {}", rzpOrderId, rzpPaymentId);
                return ResponseEntity.ok("OK");
            }

            // payment.captured validation
            String currency = paymentEntity.optString("currency", "");
            if (!"INR".equalsIgnoreCase(currency)) {
                log.error("Unsupported currency={} for order_id={} payment_id={}", currency, rzpOrderId, rzpPaymentId);
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Invalid currency");
            }

            long amountInPaise = paymentEntity.getLong("amount");
            if (amountInPaise != order.getAmountPaise()) {
                log.error("Amount mismatch for order_id={}: expected={} got={}", rzpOrderId, order.getAmountPaise(), amountInPaise);
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Amount mismatch");
            }

            // Idempotency check
            if (paymentRepository.findByRazorpayPaymentId(rzpPaymentId).isPresent()) {
                log.info("Duplicate webhook for razorpay_payment_id={}, skipping", rzpPaymentId);
                return ResponseEntity.ok("OK");
            }

            try {
                paymentService.recordPayment(
                        order.getBillId(),
                        BigDecimal.valueOf(amountInPaise),
                        "ONLINE",
                        rzpPaymentId,
                        LocalDate.now(),
                        rzpOrderId,
                        rzpPaymentId
                );
            } catch (DataIntegrityViolationException dive) {
                if (paymentRepository.findByRazorpayPaymentId(rzpPaymentId).isPresent()) {
                    log.info("Concurrent duplicate webhook for razorpay_payment_id={}, returning OK", rzpPaymentId);
                    return ResponseEntity.ok("OK");
                }
                throw dive;
            }

            log.info("Successfully processed Razorpay payment {} for bill {} (order {})", rzpPaymentId, order.getBillId(), rzpOrderId);
            return ResponseEntity.ok("OK");
        } catch (BadRequestException bre) {
            log.warn("Rejected Razorpay webhook: {}", bre.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(bre.getMessage());
        } catch (Exception e) {
            log.error("Error processing Razorpay webhook", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Error processing webhook");
        }
    }
}
