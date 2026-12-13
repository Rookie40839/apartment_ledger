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
}
