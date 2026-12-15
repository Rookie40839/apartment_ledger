package com.apartmentledger.config;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProdSecretsValidatorTest {

    private static final String STRONG_JWT = "a-strong-random-secret-value-of-sufficient-length-1234";
    private static final String SECRET_DB = "db-secret-value-xyz";

    private ProdSecretsValidator valid() {
        ProdSecretsValidator v = new ProdSecretsValidator();
        ReflectionTestUtils.setField(v, "jwtSecret", STRONG_JWT);
        ReflectionTestUtils.setField(v, "razorpayEnabled", true);
        ReflectionTestUtils.setField(v, "razorpayKeyId", "rzp_live_abc");
        ReflectionTestUtils.setField(v, "razorpayKeySecret", "live-secret");
        ReflectionTestUtils.setField(v, "razorpayWebhookSecret", "live-webhook");
        ReflectionTestUtils.setField(v, "razorpayMockEnabled", false);
        ReflectionTestUtils.setField(v, "dbPassword", SECRET_DB);
        ReflectionTestUtils.setField(v, "redisPassword", "redis-secret-xyz");
        ReflectionTestUtils.setField(v, "corsOrigins", "https://app.example.com");
        ReflectionTestUtils.setField(v, "awsEnabled", true);
        ReflectionTestUtils.setField(v, "s3Bucket", "prod-docs-bucket");
        return v;
    }

    private String failure(ProdSecretsValidator v) {
        return assertThrows(IllegalStateException.class, v::validate).getMessage();
    }

    @Test
    void validConfigPasses() {
        assertDoesNotThrow(() -> valid().validate());
    }

    @Test
    void rejectsShortJwtSecret() {
        ProdSecretsValidator v = valid();
        ReflectionTestUtils.setField(v, "jwtSecret", "too-short");
        assertTrue(failure(v).contains("at least 32 bytes"));
    }

    @Test
    void rejectsDefaultDbPassword() {
        ProdSecretsValidator v = valid();
        ReflectionTestUtils.setField(v, "dbPassword", "alpass123");
        assertTrue(failure(v).contains("POSTGRES_PASSWORD"));
    }

    @Test
    void rejectsDefaultRedisPassword() {
        ProdSecretsValidator v = valid();
        ReflectionTestUtils.setField(v, "redisPassword", "alredis123");
        assertTrue(failure(v).contains("REDIS_PASSWORD"));
    }

    @Test
    void rejectsLocalhostAndWildcardCors() {
        for (String bad : new String[]{"*", "http://localhost:3000", "https://ok.com,http://127.0.0.1:5173"}) {
            ProdSecretsValidator v = valid();
            ReflectionTestUtils.setField(v, "corsOrigins", bad);
            assertTrue(failure(v).contains("CORS_ORIGINS"), bad);
        }
    }

    @Test
    void rejectsAwsDisabledAndDefaultBucket() {
        ProdSecretsValidator v = valid();
        ReflectionTestUtils.setField(v, "awsEnabled", false);
        assertTrue(failure(v).contains("APP_AWS_ENABLED"));
        v = valid();
        ReflectionTestUtils.setField(v, "s3Bucket", "apartment-ledger-docs-dev");
        assertTrue(failure(v).contains("AWS_S3_BUCKET"));
    }

    @Test
    void rejectsMockRazorpay() {
        ProdSecretsValidator v = valid();
        ReflectionTestUtils.setField(v, "razorpayMockEnabled", true);
        assertTrue(failure(v).contains("mock-enabled"));
    }

    /** What application.yml resolves to when no RAZORPAY_* variable is set. */
    private static void defaultRazorpay(ProdSecretsValidator v) {
        ReflectionTestUtils.setField(v, "razorpayKeyId", "rzp_test_mock_id");
        ReflectionTestUtils.setField(v, "razorpayKeySecret", "mock_secret_replace_in_prod");
        ReflectionTestUtils.setField(v, "razorpayWebhookSecret", "mock_webhook_secret");
    }

    @Test
    void razorpayOffNeedsNoRazorpaySettings() {
        ProdSecretsValidator v = valid();
        ReflectionTestUtils.setField(v, "razorpayEnabled", false);
        defaultRazorpay(v);
        ReflectionTestUtils.setField(v, "razorpayMockEnabled", true);
        assertDoesNotThrow(v::validate);
    }

    @Test
    void razorpayOnStillRejectsDefaultSecrets() {
        ProdSecretsValidator v = valid();
        defaultRazorpay(v);
        String msg = failure(v);
        assertTrue(msg.contains("RAZORPAY_KEY_ID"));
        assertTrue(msg.contains("RAZORPAY_KEY_SECRET"));
        assertTrue(msg.contains("RAZORPAY_WEBHOOK_SECRET"));
    }

    @Test
    void neverLeaksSecretValuesInMessage() {
        ProdSecretsValidator v = valid();
        ReflectionTestUtils.setField(v, "jwtSecret", "short-secret-leak");
        ReflectionTestUtils.setField(v, "dbPassword", "alpass123");
        String msg = failure(v);
        assertFalse(msg.contains("short-secret-leak"));
        assertFalse(msg.contains("alpass123"));
    }
}
