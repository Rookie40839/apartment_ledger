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
    private static final String DEFAULT_DB_PASSWORD = "alpass123";
    private static final String DEFAULT_REDIS_PASSWORD = "alredis123";
    private static final String DEFAULT_S3_BUCKET = "apartment-ledger-docs-dev";
    private static final int MIN_JWT_SECRET_BYTES = 32;
    private static final String DEFAULT_RAZORPAY_KEY_ID =
            "rzp_test_mock_id";
    private static final String DEFAULT_RAZORPAY_KEY_SECRET =
            "mock_secret_replace_in_prod";
    private static final String DEFAULT_RAZORPAY_WEBHOOK_SECRET =
            "mock_webhook_secret";

    @Value("${app.jwt.secret:}")
    private String jwtSecret;

    @Value("${app.payments.razorpay.enabled:false}")
    private boolean razorpayEnabled;

    @Value("${app.razorpay.key-id:}")
    private String razorpayKeyId;

    @Value("${app.razorpay.key-secret:}")
    private String razorpayKeySecret;

    @Value("${app.razorpay.webhook-secret:}")
    private String razorpayWebhookSecret;

    @Value("${app.razorpay.mock-enabled:false}")
    private boolean razorpayMockEnabled;

    @Value("${spring.datasource.password:}")
    private String dbPassword;

    @Value("${spring.data.redis.password:}")
    private String redisPassword;

    @Value("${app.cors.allowed-origins:}")
    private String corsOrigins;

    @Value("${app.aws.enabled:false}")
    private boolean awsEnabled;

    @Value("${app.aws.s3.bucket-name:}")
    private String s3Bucket;

    @PostConstruct
    public void validate() {
        List<String> invalid = new ArrayList<>();

        if (jwtSecret == null || jwtSecret.isBlank() || DEFAULT_JWT_SECRET.equals(jwtSecret)) {
            invalid.add("JWT_SECRET (app.jwt.secret)");
        }
        if (razorpayEnabled) {
            checkRazorpay(invalid);
        }

        if (jwtSecret != null && !jwtSecret.isBlank()
                && jwtSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < MIN_JWT_SECRET_BYTES) {
            invalid.add("JWT_SECRET must be at least " + MIN_JWT_SECRET_BYTES + " bytes");
        }
        if (dbPassword == null || dbPassword.isBlank() || DEFAULT_DB_PASSWORD.equals(dbPassword)) {
            invalid.add("POSTGRES_PASSWORD (spring.datasource.password)");
        }
        if (redisPassword == null || redisPassword.isBlank() || DEFAULT_REDIS_PASSWORD.equals(redisPassword)) {
            invalid.add("REDIS_PASSWORD (spring.data.redis.password)");
        }
        if (corsOrigins == null || corsOrigins.isBlank()) {
            invalid.add("CORS_ORIGINS (app.cors.allowed-origins)");
        } else {
            for (String origin : corsOrigins.split(",")) {
                String o = origin.trim();
                if (o.equals("*") || o.contains("localhost") || o.contains("127.0.0.1")) {
                    invalid.add("CORS_ORIGINS must not contain wildcard or localhost");
                    break;
                }
            }
        }
        if (!awsEnabled) {
            invalid.add("APP_AWS_ENABLED must be true in prod");
        }
        if (s3Bucket == null || s3Bucket.isBlank() || DEFAULT_S3_BUCKET.equals(s3Bucket)) {
            invalid.add("AWS_S3_BUCKET (app.aws.s3.bucket-name)");
        }

        if (!invalid.isEmpty()) {
            throw new IllegalStateException(
                    "FATAL: Production startup aborted. Invalid production configuration: "
                            + String.join(", ", invalid));
        }
    }

    /** Only when RAZORPAY_ENABLED=true: live keys, and never the mock. */
    private void checkRazorpay(List<String> invalid) {
        if (razorpayMockEnabled) {
            invalid.add("app.razorpay.mock-enabled must be false in prod");
        }
        if (razorpayKeyId == null || razorpayKeyId.isBlank() || DEFAULT_RAZORPAY_KEY_ID.equals(razorpayKeyId)) {
            invalid.add("RAZORPAY_KEY_ID (app.razorpay.key-id)");
        }
        if (razorpayKeySecret == null || razorpayKeySecret.isBlank() || DEFAULT_RAZORPAY_KEY_SECRET.equals(razorpayKeySecret)) {
            invalid.add("RAZORPAY_KEY_SECRET (app.razorpay.key-secret)");
        }
        if (razorpayWebhookSecret == null || razorpayWebhookSecret.isBlank() || DEFAULT_RAZORPAY_WEBHOOK_SECRET.equals(razorpayWebhookSecret)) {
            invalid.add("RAZORPAY_WEBHOOK_SECRET (app.razorpay.webhook-secret)");
        }
    }
}
