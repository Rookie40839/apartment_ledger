package com.apartmentledger.accounting.service;

import java.util.Set;

/** Ledger account types. Must match le_account_type_check (latest: V25__resident_advance.sql). */
public final class LedgerAccounts {

    public static final String ACCOUNTS_RECEIVABLE = "ACCOUNTS_RECEIVABLE";
    public static final String RESIDENT_ADVANCE = "RESIDENT_ADVANCE";

    public static final Set<String> ALL = Set.of(
            ACCOUNTS_RECEIVABLE,
            "MAINTENANCE_INCOME",
            "EXPENSE",
            "BANK",
            "LATE_FEE",
            "SPECIAL_CHARGE",
            "MANUAL",
            RESIDENT_ADVANCE);

    /** Accounts kept per flat: a posting to them must carry a flat, or flat ledgers stop agreeing with the balance sheet. */
    public static final Set<String> PER_FLAT = Set.of(ACCOUNTS_RECEIVABLE, RESIDENT_ADVANCE);

    private LedgerAccounts() {
    }
}
