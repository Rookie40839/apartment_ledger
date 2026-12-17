package com.apartmentledger.accounting.service;

import java.util.Set;

/** Ledger account types. Must match le_account_type_check (latest: V42__write_offs.sql). */
public final class LedgerAccounts {

    public static final String ACCOUNTS_RECEIVABLE = "ACCOUNTS_RECEIVABLE";
    public static final String RESIDENT_ADVANCE = "RESIDENT_ADVANCE";

    /** An expense: dues the committee gave up on. Posted only by {@link BillWriteOffService}. */
    public static final String WRITE_OFF = "WRITE_OFF";

    public static final Set<String> ALL = Set.of(
            ACCOUNTS_RECEIVABLE,
            "MAINTENANCE_INCOME",
            "EXPENSE",
            "BANK",
            "LATE_FEE",
            "SPECIAL_CHARGE",
            "MANUAL",
            RESIDENT_ADVANCE,
            WRITE_OFF);

    /** Must agree with the bills and each flat's credit, so a manual journal may not touch them. */
    public static final Set<String> NOT_IN_JOURNALS = Set.of(ACCOUNTS_RECEIVABLE, RESIDENT_ADVANCE, WRITE_OFF);

    private LedgerAccounts() {
    }
}
