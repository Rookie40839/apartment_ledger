package com.apartmentledger.accounting.dto;

/** Which bills a list shows. */
public enum BillFilter {
    ALL,
    PAID,
    /** Nothing paid yet and not past the due date. */
    PENDING,
    PARTIALLY_PAID,
    /** Still owes money, and past the due date or marked OVERDUE. */
    OVERDUE,
    /** Still owes money, overdue or not. */
    DUE,
    VOID
}
