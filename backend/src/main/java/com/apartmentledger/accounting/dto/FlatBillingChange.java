package com.apartmentledger.accounting.dto;

import java.time.LocalDate;

/** One row of a flat's amount history. customAmountPaise null: the society's amount. upcoming: starts after this month, so it can be cancelled. */
public record FlatBillingChange(LocalDate effectiveFrom, Long customAmountPaise, boolean upcoming) {}
