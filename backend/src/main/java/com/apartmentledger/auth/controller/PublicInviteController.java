package com.apartmentledger.auth.controller;

import com.apartmentledger.auth.dto.InviteInfoResponse;
import com.apartmentledger.auth.service.InviteService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
}
