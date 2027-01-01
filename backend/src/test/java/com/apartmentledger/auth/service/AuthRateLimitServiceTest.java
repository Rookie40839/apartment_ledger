package com.apartmentledger.auth.service;

import com.apartmentledger.common.exception.RateLimitExceededException;
import com.apartmentledger.common.ratelimit.RateLimiter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthRateLimitServiceTest {

    @Mock
    private RateLimiter rateLimiter;
    @InjectMocks
    private AuthRateLimitService service;

    @Test
    void loginChecksPerEmailAndPerIp() {
        service.checkLogin("A@x.com", "1.2.3.4");

        verify(rateLimiter).check(startsWith("rl:login:email:"), eq(10), eq(Duration.ofMinutes(15)));
        verify(rateLimiter).check(eq("rl:login:ip:1.2.3.4"), eq(30), eq(Duration.ofMinutes(15)));
    }

    @Test
    void emailKeyIgnoresCaseAndWhitespace() {
        service.checkLogin("A@x.com", "1.2.3.4");
        service.checkLogin("  a@X.COM ", "1.2.3.4");

        verify(rateLimiter, times(2)).check(eq(captureEmailKey()), eq(10), any());
    }

    private String captureEmailKey() {
        // Both calls must produce the same key; compare through the real hash.
        return "rl:login:email:" + com.apartmentledger.common.HashUtils.sha256("a@x.com");
    }

    @Test
    void otpSendIsLimitedPerIdentifier() {
        doThrow(new RateLimitExceededException(300)).when(rateLimiter)
                .check(startsWith("rl:otp-send:id:"), eq(3), eq(Duration.ofMinutes(10)));

        assertThrows(RateLimitExceededException.class, () -> service.checkOtpSend("a@x.com", "1.2.3.4"));
        verify(rateLimiter, never()).check(startsWith("rl:otp-send:ip:"), anyInt(), any());
    }

    @Test
    void oneAddressCanAskForSixtyCodesAnHour() {
        service.checkOtpSend("a@x.com", "1.2.3.4");

        verify(rateLimiter).check(eq("rl:otp-send:ip:1.2.3.4"), eq(60), eq(Duration.ofHours(1)));
    }
}
