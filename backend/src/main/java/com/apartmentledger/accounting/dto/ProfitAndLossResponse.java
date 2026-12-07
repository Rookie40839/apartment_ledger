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
        Map<String, Long> expenseBreakdownPaise
) {}
