package com.apartmentledger.accounting.dto;

import java.time.LocalDate;
import java.util.Map;

public record ProfitAndLossResponse(
        LocalDate from,
        LocalDate to,
        long totalIncomePaise,
        long totalExpensePaise,
        long netSurplusPaise,
        Map<String, Long> incomeBreakdownPaise,
        Map<String, Long> expenseBreakdownPaise,
        String basis    // the rule below, shown under the report
) {
    public static final String BASIS = "Income counts in the month of its bill, as on the first day of that month. "
            + "Expenses count on the date of the expense. Write-offs and manual journals count on the day they were entered.";
}
