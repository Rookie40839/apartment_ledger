package com.apartmentledger.common;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.TimeZone;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** FX6: the app's calendar is IST whatever zone the JVM or the host runs in. */
class AppTimeTest {

    private final TimeZone jvmZone = TimeZone.getDefault();

    @AfterEach
    void restore() {
        AppTime.useSystemClock();
        TimeZone.setDefault(jvmZone);
    }

    @Test
    void halfPastMidnightIst_onAUtcJvm_isAlreadyTheNextDay() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        AppTime.useClock(Clock.fixed(Instant.parse("2026-12-12T19:00:00Z"), ZoneOffset.UTC));

        assertEquals(LocalDate.of(2026, 12, 12), LocalDate.now(Clock.fixed(Instant.parse("2026-12-12T19:00:00Z"),
                ZoneId.systemDefault())), "the host's own calendar is still on the 12th");
        assertEquals(LocalDate.of(2026, 12, 13), AppTime.today());
        assertEquals(ZoneId.of("Asia/Kolkata"), AppTime.now().getZone());
        assertEquals(30, AppTime.now().getMinute());
        assertEquals(0, AppTime.now().getHour());
    }

    @Test
    void theCronZoneConstantIsIst() {
        assertEquals(AppTime.ZONE, ZoneId.of(AppTime.ZONE_ID));
        assertEquals("Asia/Kolkata", AppTime.ZONE_ID);
    }
}
