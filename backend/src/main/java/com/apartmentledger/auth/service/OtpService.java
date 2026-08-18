package com.apartmentledger.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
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
        log.info("OTP generated for {} (purpose: {})", identifier, purpose);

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

        if (storedOtp != null && storedOtp.equals(otp)) {
            redisTemplate.delete(key);
            log.info("OTP verified for {} (purpose: {})", identifier, purpose);
            return true;
        }

        log.warn("OTP verification failed for {} (purpose: {})", identifier, purpose);
        return false;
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
