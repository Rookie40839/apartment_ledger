package com.apartmentledger.auth.service;

import com.apartmentledger.common.HashUtils;
import com.apartmentledger.common.ratelimit.RateLimiter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Locale;

/** The rate limits for unauthenticated auth endpoints, in one place. */
@Service
@RequiredArgsConstructor
public class AuthRateLimitService {

    private final RateLimiter rateLimiter;

    public void checkLogin(String email, String ip) {
        rateLimiter.check("rl:login:email:" + hashed(email), 10, Duration.ofMinutes(15));
        rateLimiter.check("rl:login:ip:" + ip, 30, Duration.ofMinutes(15));
    }

    public void checkOtpSend(String identifier, String ip) {
        rateLimiter.check("rl:otp-send:id:" + hashed(identifier), 3, Duration.ofMinutes(10));
        // Neighbours on one Wi-Fi, and phones of one mobile operator, share an address: leave room for a society signing up.
        rateLimiter.check("rl:otp-send:ip:" + ip, 60, Duration.ofHours(1));
    }

    /** Covers OTP verify, OTP login and password reset. The per-OTP attempt cap lives in OtpService. */
    public void checkOtpVerify(String identifier, String ip) {
        rateLimiter.check("rl:otp-verify:id:" + hashed(identifier), 15, Duration.ofMinutes(15));
        rateLimiter.check("rl:otp-verify:ip:" + ip, 30, Duration.ofMinutes(15));
    }

    private static String hashed(String value) {
        String normalized = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return HashUtils.sha256(normalized);
    }
}
