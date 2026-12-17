package com.apartmentledger.common;

import java.util.Locale;

/** One email = one account: every email the platform stores, looks up or keys on is normalised here. */
public final class Emails {

    private Emails() {
    }

    /** Trimmed and lower-cased (Locale.ROOT); null stays null. */
    public static String normalize(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    /** a***@gmail.com: enough for its owner to recognise, not enough for anyone else to use. */
    public static String mask(String email) {
        int at = email == null ? -1 : email.lastIndexOf('@');
        return at < 1 ? "***" : email.charAt(0) + "***" + email.substring(at);
    }
}
