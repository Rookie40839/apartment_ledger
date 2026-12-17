package com.apartmentledger.auth.controller;

import com.apartmentledger.auth.dto.InviteEmailCodeRequest;
import com.apartmentledger.auth.dto.InviteInfoResponse;
import com.apartmentledger.auth.dto.OtpSendRequest;
import com.apartmentledger.auth.dto.OtpVerifyRequest;
import com.apartmentledger.auth.dto.OtpVerifyResponse;
import com.apartmentledger.auth.service.InviteService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

@Slf4j
@RestController
@RequestMapping(value = "/api/v1/invite", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class PublicInviteController {

    private static final int MAX_REQUESTS_PER_MINUTE = 20;

    private final InviteService inviteService;
    private final StringRedisTemplate redisTemplate;
    private final com.apartmentledger.auth.service.AuthService authService;
    private final com.apartmentledger.auth.service.AuthRateLimitService rateLimits;

    @GetMapping("/{token}/info")
    public ResponseEntity<?> getInviteInfo(@PathVariable String token, HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        String key = "rate_limit:invite_info:" + ip;
        try {
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redisTemplate.expire(key, Duration.ofMinutes(1));
            }
            if (count != null && count > MAX_REQUESTS_PER_MINUTE) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .body(java.util.Map.of("message", "Too many requests"));
            }
        } catch (Exception e) {
            log.warn("Redis rate limit check skipped: {}", e.getMessage());
        }

        InviteInfoResponse info = inviteService.getPublicInviteInfo(token);
        return ResponseEntity.ok(info);
    }

    /** W6: the form only knows the masked address, so the server emails the code to the invited one. */
    @PostMapping("/{token}/email-code")
    public ResponseEntity<Void> sendEmailCode(@PathVariable String token, HttpServletRequest request) {
        String email = inviteService.invitedEmail(token);
        rateLimits.checkOtpSend(email, request.getRemoteAddr());
        authService.sendOtp(new OtpSendRequest(email, "REGISTRATION"));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{token}/email-code/verify")
    public ResponseEntity<OtpVerifyResponse> verifyEmailCode(@PathVariable String token,
                                                             @Valid @RequestBody InviteEmailCodeRequest body,
                                                             HttpServletRequest request) {
        String email = inviteService.invitedEmail(token);
        rateLimits.checkOtpVerify(email, request.getRemoteAddr());
        return ResponseEntity.ok(authService.verifyOtp(new OtpVerifyRequest(email, "REGISTRATION", body.otp())));
    }
}
