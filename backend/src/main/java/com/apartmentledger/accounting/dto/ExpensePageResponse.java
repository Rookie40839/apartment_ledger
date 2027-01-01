package com.apartmentledger.accounting.dto;

import com.apartmentledger.accounting.entity.Expense;
import java.util.List;

/** One page of expenses. {@code totalPaise} is the sum of every expense that matches, not only of this page. */
public record ExpensePageResponse(List<Expense> items, int page, int size, long total, long totalPaise) {
}
