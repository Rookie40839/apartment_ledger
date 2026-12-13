package com.apartmentledger.accounting.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@Entity
@Table(name = "expense_categories")
public class ExpenseCategory {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "monthly_budget_paise")
    private Long monthlyBudgetPaise;

    @Column(name = "is_default", nullable = false)
    private Boolean isDefault = false;

    // EX-004, filled in for the category list (not stored): this IST month's spend against the budget.
    @Transient
    private Long spentThisMonthPaise;

    /** Null when the category has no budget. */
    @Transient
    private Integer budgetUsedPercent;

    @Transient
    private Boolean overBudget;
}
