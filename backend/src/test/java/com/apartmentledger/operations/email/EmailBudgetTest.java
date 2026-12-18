package com.apartmentledger.operations.email;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.apartmentledger.common.AppTime;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/** L3: 300 a day, 60 of them kept for CRITICAL mail. Redis is a map here. */
@ExtendWith(OutputCaptureExtension.class)
class EmailBudgetTest {

    private final Map<String, Long> counters = new HashMap<>();
    private StringRedisTemplate redis;
    private final EmailSender provider = mock(EmailSender.class);

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.increment(anyString())).thenAnswer(i -> counters.merge(i.getArgument(0), 1L, Long::sum));
        when(ops.decrement(anyString())).thenAnswer(i -> counters.merge(i.getArgument(0), -1L, Long::sum));
        day("2026-12-18T10:00:00Z");
    }

    @AfterEach
    void realClock() {
        AppTime.useSystemClock();
    }

    private static void day(String instant) {
        AppTime.useClock(Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    private static EmailMessage mail(EmailCategory category) {
        return EmailMessage.of(category, "t", "a@x.test", "s", "h");
    }

    @Test
    void criticalMailGoesPastTheThresholdAndBulkIsSkipped(CapturedOutput out) {
        BudgetedEmailSender sender = new BudgetedEmailSender(new EmailBudget(redis, 5, 2), provider);

        for (int i = 0; i < 6; i++) sender.send(mail(EmailCategory.BULK));
        sender.send(mail(EmailCategory.NORMAL));
        sender.send(mail(EmailCategory.CRITICAL));
        sender.send(mail(EmailCategory.CRITICAL));
        sender.send(mail(EmailCategory.CRITICAL));

        verify(provider, times(3)).send(argThat(m -> m.category() == EmailCategory.BULK));
        verify(provider, never()).send(argThat(m -> m.category() == EmailCategory.NORMAL));
        verify(provider, times(3)).send(argThat(m -> m.category() == EmailCategory.CRITICAL));
        assertEquals(6L, counters.get("email:sent:2026-12-18"), "only what was sent is counted");
        assertEquals(3L, counters.get("email:skipped:2026-12-18:BULK"));
        assertEquals(2, out.getAll().split("Email skipped: daily limit", -1).length - 1,
                "once per category per day: " + out.getAll());
        assertTrue(out.getAll().contains("BULK email is skipped"));
        assertTrue(out.getAll().contains("NORMAL email is skipped"));
        verify(redis).expire(eq("email:sent:2026-12-18"), eq(java.time.Duration.ofDays(2)));
    }

    @Test
    void theCounterStartsAgainOnTheNextIstDay() {
        BudgetedEmailSender sender = new BudgetedEmailSender(new EmailBudget(redis, 3, 1), provider);
        // 18:00 UTC on the 18th is 23:30 IST on the 18th; 18:31 UTC is 00:01 IST on the 19th.
        day("2026-12-18T18:00:00Z");
        for (int i = 0; i < 3; i++) sender.send(mail(EmailCategory.BULK));
        verify(provider, times(2)).send(any());

        day("2026-12-18T18:31:00Z");
        sender.send(mail(EmailCategory.BULK));
        verify(provider, times(3)).send(any());
        assertEquals(1L, counters.get("email:sent:2026-12-19"));
    }

    @Test
    void aLimitOfZeroTurnsTheBudgetOff() {
        BudgetedEmailSender sender = new BudgetedEmailSender(new EmailBudget(redis, 0, 60), provider);
        for (int i = 0; i < 10; i++) sender.send(mail(EmailCategory.BULK));
        verify(provider, times(10)).send(any());
        verifyNoInteractions(redis);
    }

    @Test
    void withRedisDownMailStillGoesAndThatIsLoggedOnce(CapturedOutput out) {
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("down"));
        BudgetedEmailSender sender = new BudgetedEmailSender(new EmailBudget(redis, 5, 2), provider);
        for (int i = 0; i < 4; i++) sender.send(mail(EmailCategory.BULK));
        verify(provider, times(4)).send(any());
        assertEquals(2, out.getAll().split("Email budget unavailable", -1).length);
    }
}
