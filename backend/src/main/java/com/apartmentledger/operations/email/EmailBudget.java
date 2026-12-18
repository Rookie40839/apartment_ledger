package com.apartmentledger.operations.email;

import com.apartmentledger.common.AppTime;
import java.time.Duration;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * L3: Brevo's free plan sends 300 emails a day. A Redis counter per IST date keeps {@code reserve} of them for
 * CRITICAL mail (OTPs), so a reminder run cannot lock residents out. NORMAL and BULK mail is skipped once the rest
 * is used; the in-app notification and push still go. A limit of 0 turns this off. If Redis is down, mail goes.
 * The first skip of each category in a day is logged; {@code email:skipped:<date>:<category>} counts them all.
 */
@Slf4j
public class EmailBudget {

    private static final Duration KEEP = Duration.ofDays(2);

    private final StringRedisTemplate redis;
    private final long limit;
    private final long reserve;
    private final AtomicBoolean redisDownLogged = new AtomicBoolean();

    public EmailBudget(StringRedisTemplate redis, long limit, long reserve) {
        this.redis = redis;
        this.limit = limit;
        this.reserve = Math.max(0, Math.min(reserve, limit));
    }

    static String sentKey(LocalDate day) {
        return "email:sent:" + day;
    }

    /** True when this email may go now; counts it. */
    public boolean take(EmailCategory category) {
        if (limit <= 0) return true;
        LocalDate today = AppTime.today();
        try {
            Long sent = redis.opsForValue().increment(sentKey(today));
            if (sent != null && sent == 1) redis.expire(sentKey(today), KEEP);
            if (category == EmailCategory.CRITICAL || sent == null || sent <= limit - reserve) {
                return true;
            }
            redis.opsForValue().decrement(sentKey(today)); // not sent, so not counted
            skipped(today, category);
            return false;
        } catch (RuntimeException e) {
            if (redisDownLogged.compareAndSet(false, true)) {
                log.warn("Email budget unavailable (Redis): sending without a daily limit until it is back", e);
            }
            return true;
        }
    }

    private void skipped(LocalDate today, EmailCategory category) {
        String key = "email:skipped:" + today + ":" + category;
        Long n = redis.opsForValue().increment(key);
        if (n != null && n == 1) redis.expire(key, KEEP);
        if (n != null && n == 1) {
            log.warn("Email skipped: daily limit ({} of {} kept for critical mail). {} email is skipped for the rest of "
                    + "the day; the count is in Redis key {}", reserve, limit, category, key);
        }
    }
}
