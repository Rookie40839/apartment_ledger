package com.apartmentledger.common;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * The society's calendar. Societies are in India, so "today", due dates and report day
 * boundaries are in IST, whatever time zone the server or the JVM runs in. Never rely on
 * the host's TZ: use {@link #today()} for business dates and {@link #now()} for schedules.
 */
public final class AppTime {

    /** For annotations, which need a constant string: {@code @Scheduled(zone = AppTime.ZONE_ID)}. */
    public static final String ZONE_ID = "Asia/Kolkata";
    public static final ZoneId ZONE = ZoneId.of(ZONE_ID);

    private static final Clock SYSTEM = Clock.system(ZONE);
    private static volatile Clock clock = SYSTEM;

    private AppTime() {
    }

    /** Today's date in IST. */
    public static LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    /** The current moment, expressed in IST (so cron expressions and day boundaries are IST). */
    public static ZonedDateTime now() {
        return ZonedDateTime.now(clock.withZone(ZONE));
    }

    /** Tests only: pin the clock. The zone of {@code fixed} does not matter; dates are always IST. */
    public static void useClock(Clock fixed) {
        clock = fixed;
    }

    /** Tests only: back to the real clock. */
    public static void useSystemClock() {
        clock = SYSTEM;
    }
}
