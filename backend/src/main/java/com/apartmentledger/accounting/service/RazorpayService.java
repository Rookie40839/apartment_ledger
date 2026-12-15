package com.apartmentledger.accounting.service;

import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import com.razorpay.Utils;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
@ConditionalOnProperty(name = "app.payments.razorpay.enabled", havingValue = "true")
@Slf4j
public class RazorpayService {

    private final RazorpayClient razorpayClient;
    private final String webhookSecret;
    private final boolean mockMode;

    public RazorpayService(
            @Value("${app.razorpay.key-id}") String keyId,
            @Value("${app.razorpay.key-secret}") String keySecret,
            @Value("${app.razorpay.webhook-secret}") String webhookSecret,
            @Value("${app.razorpay.mock-enabled:false}") boolean mockEnabled
    ) {
        this.webhookSecret = webhookSecret;
        this.mockMode = mockEnabled;
        try {
            this.razorpayClient = new RazorpayClient(keyId, keySecret);
        } catch (RazorpayException e) {
            log.error("Failed to initialize Razorpay Client", e);
            throw new RuntimeException("Payment Gateway configuration error", e);
        }
    }

    /**
     * Creates a Razorpay Order
     * @param amountInPaise The amount in paise (BIGINT format)
     * @param internalReceiptId Our internal bill ID or reference ID
     * @return The Razorpay order ID (e.g., order_XYZ123)
     */
    public String createOrder(BigDecimal amountInPaise, String internalReceiptId, java.util.UUID billId, java.util.UUID societyId) {
        if (mockMode) {
            String mockOrderId = "order_mock_" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 14);
            log.info("Mock Razorpay order created: {} for receipt {} billId={} societyId={} amount={}",
                    mockOrderId, internalReceiptId, billId, societyId, amountInPaise);
            return mockOrderId;
        }
        try {
            JSONObject orderRequest = new JSONObject();
            orderRequest.put("amount", amountInPaise.longValue()); // amount in the smallest currency unit
            orderRequest.put("currency", "INR");
            orderRequest.put("receipt", internalReceiptId);
            JSONObject notes = new JSONObject();
            if (billId != null) {
                notes.put("billId", billId.toString());
            }
            if (societyId != null) {
                notes.put("societyId", societyId.toString());
            }
            orderRequest.put("notes", notes);

            Order order = razorpayClient.orders.create(orderRequest);
            return order.get("id");
        } catch (RazorpayException e) {
            log.error("Failed to create Razorpay order for receipt {}", internalReceiptId, e);
            throw new RuntimeException("Failed to initiate online payment", e);
        }
    }

    /**
     * Verifies the HMAC SHA256 signature sent by Razorpay webhook
     * @param payload The raw JSON payload string
     * @param signature The signature from the X-Razorpay-Signature header
     * @return true if valid, false otherwise
     */
    public boolean verifyWebhookSignature(String payload, String signature) {
        try {
            return Utils.verifyWebhookSignature(payload, signature, webhookSecret);
        } catch (RazorpayException e) {
            log.error("Webhook signature verification failed", e);
            return false;
        }
    }
}
