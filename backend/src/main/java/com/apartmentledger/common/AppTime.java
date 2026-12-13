package com.apartmentledger.common;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * The society's calendar. Societies are in India, so "today", due dates and report day
 * boundaries are in IST, whatever time zone the server runs in.
 */
public final class AppTime {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private AppTime() {
    }

    public static LocalDate today() {
        return LocalDate.now(ZONE);
    }
}
