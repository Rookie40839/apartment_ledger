package com.apartmentledger.common.ratelimit;

import com.apartmentledger.common.exception.RateLimitExceededException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RateLimiterTest {

    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> ops;
    @InjectMocks
    private RateLimiter limiter;

    @Test
    void allowsUpToMaxThenBlocksWithRetryAfter() {
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.increment("k")).thenReturn(1L, 2L, 3L);
        when(redis.getExpire("k", TimeUnit.SECONDS)).thenReturn(600L);

        assertTrue(limiter.tryAcquire("k", 2, Duration.ofMinutes(10)).allowed());
        assertTrue(limiter.tryAcquire("k", 2, Duration.ofMinutes(10)).allowed());
        RateLimiter.Result third = limiter.tryAcquire("k", 2, Duration.ofMinutes(10));

        assertFalse(third.allowed());
        assertEquals(600L, third.retryAfterSeconds());
    }

    @Test
    void setsExpiryWhenKeyHasNoTtl() {
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.increment("k")).thenReturn(1L);
        when(redis.getExpire("k", TimeUnit.SECONDS)).thenReturn(-1L);

        limiter.tryAcquire("k", 5, Duration.ofMinutes(10));

        verify(redis).expire("k", Duration.ofMinutes(10));
    }

    @Test
    void failsOpenWhenRedisIsDown() {
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("down"));

        assertTrue(limiter.tryAcquire("k", 1, Duration.ofMinutes(1)).allowed());
    }

    @Test
    void checkThrowsWhenOverLimit() {
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.increment("k")).thenReturn(2L);
        when(redis.getExpire("k", TimeUnit.SECONDS)).thenReturn(90L);

        RateLimitExceededException ex = assertThrows(RateLimitExceededException.class,
                () -> limiter.check("k", 1, Duration.ofMinutes(1)));

        assertEquals(90L, ex.getRetryAfterSeconds());
    }
}
