package com.apartmentledger.operations.dto;

import java.time.LocalDate;
import java.util.List;
import lombok.Data;

@Data
public class AdminDashboardResponse {
    private long totalFlats;
    private long activeResidents;
    private long openComplaints;
    private long totalOverdueAmount; // paise
    private long pendingApprovalCount; // for registrations

    // DS4 (additive), all paise unless a count. Computed in SQL for the caller's society.
    /** This month's bills (not void): billed total and the part already paid. */
    private long monthBilledPaise;
    private long monthCollectedPaise;
    /** Flats with at least one unpaid bill past its due date. */
    private long flatsBehind;
    /** The last 6 months including this one, oldest first; months without bills are 0. */
    private List<TrendPoint> collectionTrend = List.of();
    /** Overdue money by days past the due date. */
    private Ageing ageing = new Ageing(0, 0, 0, 0);
    private long expensesThisMonthPaise;
    private long expensesLastMonthPaise;
    /** The same 6 months as collectionTrend, oldest first; months without expenses are 0. Deleted expenses never count. */
    private List<ExpensePoint> expenseTrend = List.of();
    /** Sum of the expense categories' monthly budgets, or null when no budget is set. */
    private Long monthlyBudgetPaise;
    /** Flats with no maintenance bill for this month. */
    private long billsNotGenerated;
    /** Open or in-progress complaints with nobody assigned. */
    private long unassignedComplaints;
    /** Payments held for review. */
    private long flaggedPayments;
    /** B2: payments residents submitted with a UTR, waiting for the committee to confirm. */
    private long submittedPayments;

    public record TrendPoint(LocalDate month, long expectedPaise, long collectedPaise) {}

    public record ExpensePoint(LocalDate month, long amountPaise) {}

    public record Ageing(long days0to30, long days31to60, long days61to90, long days90plus) {}
}
