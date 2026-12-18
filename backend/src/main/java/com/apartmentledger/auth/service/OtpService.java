package com.apartmentledger.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;

/**
 * OTP service backed by Redis.
 * OTPs are stored with key pattern: otp:{identifier}:{purpose}
 * TTL: 300 seconds (5 minutes).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OtpService {

    private final StringRedisTemplate redisTemplate;
    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${app.otp.expiry-seconds:300}")
    private int expirySeconds;

    @Value("${app.otp.length:6}")
    private int otpLength;

    @Value("${app.otp.max-attempts:5}")
    private int maxAttempts;

    /**
     * Generate and store an OTP in Redis.
     *
     * @param identifier email or mobile number
     * @param purpose    e.g., "LOGIN", "REGISTRATION", "CHANGE_PASSWORD"
     * @return the generated OTP (for sending via email/SMS)
     */
    public String generateOtp(String identifier, String purpose) {
        String otp = generateNumericOtp();
        String key = buildKey(identifier, purpose);

        redisTemplate.opsForValue().set(key, otp, Duration.ofSeconds(expirySeconds));
        redisTemplate.delete(attemptsKey(identifier, purpose));
        log.info("OTP generated for {} (purpose: {})", com.apartmentledger.common.Emails.mask(identifier), purpose);

        return otp;
    }

    /**
     * Verify an OTP. Deletes the key on successful verification (single-use).
     *
     * @return true if OTP is valid
     */
    public boolean verifyOtp(String identifier, String purpose, String otp) {
        String key = buildKey(identifier, purpose);
        String storedOtp = redisTemplate.opsForValue().get(key);
        if (storedOtp == null || otp == null) {
            return false;
        }
        if (MessageDigest.isEqual(storedOtp.getBytes(StandardCharsets.UTF_8), otp.getBytes(StandardCharsets.UTF_8))) {
            redisTemplate.delete(key);
            redisTemplate.delete(attemptsKey(identifier, purpose));
            log.info("OTP verified (purpose: {})", purpose);
            return true;
        }
        // Wrong guess: after maxAttempts the OTP is destroyed, so it cannot be brute-forced.
        String attemptsKey = attemptsKey(identifier, purpose);
        Long attempts = redisTemplate.opsForValue().increment(attemptsKey);
        if (attempts != null && attempts >= maxAttempts) {
            redisTemplate.delete(key);
            redisTemplate.delete(attemptsKey);
            log.warn("OTP destroyed after {} failed attempts (purpose: {})", attempts, purpose);
        } else if (attempts != null && attempts == 1) {
            redisTemplate.expire(attemptsKey, Duration.ofSeconds(expirySeconds));
        }
        log.warn("OTP verification failed (purpose: {})", purpose);
        return false;
    }

    /** Minutes an OTP stays valid, for display in emails. */
    public int expiryMinutes() {
        return Math.max(1, expirySeconds / 60);
    }

    private String attemptsKey(String identifier, String purpose) {
        return "otp_attempts:" + identifier + ":" + purpose;
    }

    private String buildKey(String identifier, String purpose) {
        return "otp:" + identifier + ":" + purpose;
    }

    private String generateNumericOtp() {
        int bound = (int) Math.pow(10, otpLength);
        int otp = secureRandom.nextInt(bound);
        return String.format("%0" + otpLength + "d", otp);
    }
}
