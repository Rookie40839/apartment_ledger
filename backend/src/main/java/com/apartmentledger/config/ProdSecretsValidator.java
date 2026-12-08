package com.apartmentledger.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@Profile("prod")
public class ProdSecretsValidator {

    private static final String DEFAULT_JWT_SECRET =
            "default-dev-secret-change-in-production-must-be-256-bits-long-at-least";
    private static final String DEFAULT_RAZORPAY_KEY_ID =
            "rzp_test_mock_id";
    private static final String DEFAULT_RAZORPAY_KEY_SECRET =
            "mock_secret_replace_in_prod";
    private static final String DEFAULT_RAZORPAY_WEBHOOK_SECRET =
            "mock_webhook_secret";

    @Value("${app.jwt.secret:}")
    private String jwtSecret;

    @Value("${app.razorpay.key-id:}")
    private String razorpayKeyId;

    @Value("${app.razorpay.key-secret:}")
    private String razorpayKeySecret;

    @Value("${app.razorpay.webhook-secret:}")
    private String razorpayWebhookSecret;

    @Value("${app.razorpay.mock-enabled:false}")
    private boolean razorpayMockEnabled;

    @PostConstruct
    public void validate() {
        List<String> invalid = new ArrayList<>();

        if (razorpayMockEnabled) {
            invalid.add("app.razorpay.mock-enabled must be false in prod");
        }
        if (razorpayKeyId == null || razorpayKeyId.isBlank() || DEFAULT_RAZORPAY_KEY_ID.equals(razorpayKeyId)) {
            invalid.add("RAZORPAY_KEY_ID (app.razorpay.key-id)");
        }
        if (jwtSecret == null || jwtSecret.isBlank() || DEFAULT_JWT_SECRET.equals(jwtSecret)) {
            invalid.add("JWT_SECRET (app.jwt.secret)");
        }
        if (razorpayKeySecret == null || razorpayKeySecret.isBlank() || DEFAULT_RAZORPAY_KEY_SECRET.equals(razorpayKeySecret)) {
            invalid.add("RAZORPAY_KEY_SECRET (app.razorpay.key-secret)");
        }
        if (razorpayWebhookSecret == null || razorpayWebhookSecret.isBlank() || DEFAULT_RAZORPAY_WEBHOOK_SECRET.equals(razorpayWebhookSecret)) {
            invalid.add("RAZORPAY_WEBHOOK_SECRET (app.razorpay.webhook-secret)");
        }

        if (!invalid.isEmpty()) {
            throw new IllegalStateException(
                    "FATAL: Production startup aborted. Invalid production configuration: "
                            + String.join(", ", invalid));
        }
    }
}
