package com.apartmentledger.auth.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OtpServiceTest {

    private static final String OTP_KEY = "otp:a@x.com:LOGIN";
    private static final String ATTEMPTS_KEY = "otp_attempts:a@x.com:LOGIN";

    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> ops;
    private OtpService service;

    @BeforeEach
    void setUp() {
        service = new OtpService(redis);
        ReflectionTestUtils.setField(service, "expirySeconds", 300);
        ReflectionTestUtils.setField(service, "otpLength", 6);
        ReflectionTestUtils.setField(service, "maxAttempts", 5);
        lenient().when(redis.opsForValue()).thenReturn(ops);
    }

    @Test
    void correctOtpIsAcceptedOnceAndDeleted() {
        when(ops.get(OTP_KEY)).thenReturn("123456");

        assertTrue(service.verifyOtp("a@x.com", "LOGIN", "123456"));

        verify(redis).delete(OTP_KEY);
        verify(redis).delete(ATTEMPTS_KEY);
    }

    @Test
    void missingOtpIsRejected() {
        when(ops.get(OTP_KEY)).thenReturn(null);

        assertFalse(service.verifyOtp("a@x.com", "LOGIN", "123456"));
    }

    @Test
    void wrongOtpUnderTheLimitKeepsTheOtp() {
        when(ops.get(OTP_KEY)).thenReturn("123456");
        when(ops.increment(ATTEMPTS_KEY)).thenReturn(2L);

        assertFalse(service.verifyOtp("a@x.com", "LOGIN", "000000"));

        verify(redis, never()).delete(OTP_KEY);
    }

    @Test
    void fifthWrongOtpDestroysTheOtp() {
        when(ops.get(OTP_KEY)).thenReturn("123456");
        when(ops.increment(ATTEMPTS_KEY)).thenReturn(5L);

        assertFalse(service.verifyOtp("a@x.com", "LOGIN", "000000"));

        verify(redis).delete(OTP_KEY);
    }
}
