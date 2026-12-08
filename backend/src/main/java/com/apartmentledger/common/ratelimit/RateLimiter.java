package com.apartmentledger.common.ratelimit;

import com.apartmentledger.common.exception.RateLimitExceededException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Fixed-window rate limiter on Redis, shared by every app instance.
 * Fails open (allows the call) if Redis is unreachable, so an outage never locks everyone out.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RateLimiter {

    public record Result(boolean allowed, long retryAfterSeconds) {}

    private final StringRedisTemplate redisTemplate;

    public Result tryAcquire(String key, int max, Duration window) {
        try {
            Long count = redisTemplate.opsForValue().increment(key);
            if (count == null) {
                return new Result(true, 0);
            }
            Long ttl = redisTemplate.getExpire(key, TimeUnit.SECONDS);
            if (ttl == null || ttl < 0) {
                // First hit, or a key left without expiry by a crash between INCR and EXPIRE.
                redisTemplate.expire(key, window);
                ttl = window.getSeconds();
            }
            if (count > max) {
                return new Result(false, Math.max(ttl, 1));
            }
            return new Result(true, 0);
        } catch (RuntimeException e) {
            log.warn("Rate limiter unavailable, allowing request for key prefix {}: {}", prefix(key), e.getMessage());
            return new Result(true, 0);
        }
    }

    /** Like {@link #tryAcquire} but throws {@link RateLimitExceededException} when over the limit. */
    public void check(String key, int max, Duration window) {
        Result result = tryAcquire(key, max, window);
        if (!result.allowed()) {
            throw new RateLimitExceededException(result.retryAfterSeconds());
        }
    }

    private static String prefix(String key) {
        int i = key.lastIndexOf(':');
        return i > 0 ? key.substring(0, i) : "rl";
    }
}
