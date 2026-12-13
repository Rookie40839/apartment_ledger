package com.apartmentledger.auth.service;

import com.apartmentledger.common.Emails;
import com.apartmentledger.common.exception.BadRequestException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Registration proves the email belongs to the person (RM-003): /auth/otp/verify stores a token
 * under "verified:&lt;email&gt;" and registration must present it. The token is single-use.
 */
@Service
public class EmailVerificationService {

    static final String KEY_PREFIX = "verified:";

    private final StringRedisTemplate redis;
    private final boolean required;

    public EmailVerificationService(StringRedisTemplate redis,
                                    @Value("${app.email-verification.required:true}") boolean required) {
        this.redis = redis;
        this.required = required;
    }

    public static String key(String email) {
        return KEY_PREFIX + Emails.normalize(email);
    }

    /**
     * Throws 400 unless [token] is the one issued for [email]. With app.email-verification.required
     * off (one release, for old app builds) a missing token is allowed, but a wrong one never is.
     */
    public void requireVerified(String email, String token) {
        if (token == null || token.isBlank()) {
            if (!required) {
                return;
            }
            throw new BadRequestException("Verify your email with the code we sent first");
        }
        String key = key(email);
        String stored = redis.opsForValue().get(key);
        if (stored == null || !MessageDigest.isEqual(stored.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8))) {
            throw new BadRequestException("Email verification failed or expired. Please verify again.");
        }
        // Spent once the registration commits; a rolled-back registration can try again.
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    redis.delete(key);
                }
            });
        } else {
            redis.delete(key);
        }
    }
}
