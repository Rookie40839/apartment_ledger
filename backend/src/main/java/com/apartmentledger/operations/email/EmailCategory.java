package com.apartmentledger.operations.email;

/**
 * L3: how much an email matters when the day's sending budget runs low. CRITICAL always goes; the others go
 * while there is room above the part of the budget kept for CRITICAL.
 */
public enum EmailCategory {
    /** Sign-in and account mail: OTP, password reset, invite code, account approval. */
    CRITICAL,
    /** About one person's own money or request: receipts, payment confirmed or rejected, complaints, committee alerts. */
    NORMAL,
    /** The same mail to many people: dues and meeting reminders, new bills, the admin digest, notices. */
    BULK
}
