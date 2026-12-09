package com.apartmentledger.auth.verification;

import java.util.regex.Pattern;

/** Turns the way people type a mobile number into E.164, so it can be compared with a verified one. */
public final class PhoneNumbers {

    private static final Pattern INDIAN = Pattern.compile("^(?:\\+?91|0)?([6-9]\\d{9})$");

    private PhoneNumbers() {}

    /** Indian numbers (with or without +91, 91 or a leading 0) become +91XXXXXXXXXX; anything else is only de-spaced. */
    public static String toE164(String raw) {
        if (raw == null) {
            return "";
        }
        String compact = raw.replaceAll("[\\s\\-()]", "");
        var matcher = INDIAN.matcher(compact);
        return matcher.matches() ? "+91" + matcher.group(1) : compact;
    }
}
