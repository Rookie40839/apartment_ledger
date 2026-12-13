package com.apartmentledger.accounting.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** RP-003: expenses between two dates (inclusive), itemised and totalled per category. */
public record ExpenseReportResponse(
        LocalDate from,
        LocalDate to,
        UUID categoryId,
        long totalPaise,
        int expenseCount,
        List<CategoryTotal> categories
) {
    public record CategoryTotal(UUID categoryId, String categoryName, long totalPaise, List<Item> items) {}

    public record Item(UUID id, LocalDate expenseDate, String vendor, String description, long amountPaise) {}
}
