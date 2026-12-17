package com.apartmentledger.operations.service;

import com.apartmentledger.operations.dto.AdminDashboardResponse;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * DS4 (ADM-01): the admin dashboard's figures, computed in SQL. Every query names the caller's
 * society explicitly (row level security also applies). "Today" is the IST date passed in.
 * Void bills never count; overdue means unpaid and past the due date.
 */
@Component
@RequiredArgsConstructor
public class AdminDashboardQueries {

    private final NamedParameterJdbcTemplate jdbc;

    private static final String OUTSTANDING = "(b.total_paise - b.amount_paid_paise - b.written_off_paise)";
    private static final String UNPAID = "b.status <> 'VOID' AND b.total_paise > b.amount_paid_paise + b.written_off_paise";

    public void fill(AdminDashboardResponse res, UUID societyId, LocalDate today) {
        LocalDate month = today.withDayOfMonth(1);
        MapSqlParameterSource p = new MapSqlParameterSource()
                .addValue("s", societyId)
                .addValue("today", today)
                .addValue("month", month)
                .addValue("nextMonth", month.plusMonths(1))
                .addValue("lastMonth", month.minusMonths(1))
                .addValue("trendStart", month.minusMonths(5));

        // Collection hero: this month's bills (all types), billed against paid. LEAST here and in the trend:
        // before W4 a bill whose late fee was waived after payment kept more paid than owed.
        Map<String, Object> hero = jdbc.queryForMap("""
                SELECT COALESCE(SUM(b.total_paise), 0) AS billed, COALESCE(SUM(LEAST(b.amount_paid_paise, b.total_paise)), 0) AS collected
                FROM bills b WHERE b.society_id = :s AND b.status <> 'VOID' AND b.billing_month = :month
                """, p);
        res.setMonthBilledPaise(num(hero.get("billed")));
        res.setMonthCollectedPaise(num(hero.get("collected")));
        res.setFlatsBehind(count("""
                SELECT COUNT(DISTINCT b.flat_id) FROM bills b
                WHERE b.society_id = :s AND %s AND b.due_date < :today
                """.formatted(UNPAID), p));

        // Collection trend: the last 6 months including this one, oldest first, months with no bills as 0.
        Map<LocalDate, long[]> byMonth = new java.util.TreeMap<>();
        for (int i = 5; i >= 0; i--) byMonth.put(month.minusMonths(i), new long[] {0, 0});
        jdbc.query("""
                SELECT b.billing_month AS m, SUM(b.total_paise) AS expected, SUM(LEAST(b.amount_paid_paise, b.total_paise)) AS collected
                FROM bills b WHERE b.society_id = :s AND b.status <> 'VOID'
                  AND b.billing_month >= :trendStart AND b.billing_month < :nextMonth
                GROUP BY b.billing_month
                """, p, rs -> {
            LocalDate m = rs.getObject("m", LocalDate.class).withDayOfMonth(1);
            long[] v = byMonth.get(m);
            if (v != null) {
                v[0] += rs.getLong("expected");
                v[1] += rs.getLong("collected");
            }
        });
        List<AdminDashboardResponse.TrendPoint> trend = new ArrayList<>();
        byMonth.forEach((m, v) -> trend.add(new AdminDashboardResponse.TrendPoint(m, v[0], v[1])));
        res.setCollectionTrend(trend);

        // Ageing of overdue money by days past the due date.
        Map<String, Object> age = jdbc.queryForMap("""
                SELECT
                  COALESCE(SUM(CASE WHEN :today - b.due_date BETWEEN 1 AND 30 THEN %1$s END), 0) AS d30,
                  COALESCE(SUM(CASE WHEN :today - b.due_date BETWEEN 31 AND 60 THEN %1$s END), 0) AS d60,
                  COALESCE(SUM(CASE WHEN :today - b.due_date BETWEEN 61 AND 90 THEN %1$s END), 0) AS d90,
                  COALESCE(SUM(CASE WHEN :today - b.due_date > 90 THEN %1$s END), 0) AS d90plus
                FROM bills b WHERE b.society_id = :s AND %2$s AND b.due_date < :today
                """.formatted(OUTSTANDING, UNPAID), p);
        res.setAgeing(new AdminDashboardResponse.Ageing(num(age.get("d30")), num(age.get("d60")),
                num(age.get("d90")), num(age.get("d90plus"))));

        // Expenses against the monthly budget (sum of category budgets; null when none is set).
        res.setExpensesThisMonthPaise(count("""
                SELECT COALESCE(SUM(e.amount_paise), 0) FROM expenses e
                WHERE e.society_id = :s AND NOT e.deleted AND e.expense_date >= :month AND e.expense_date < :nextMonth
                """, p));
        res.setExpensesLastMonthPaise(count("""
                SELECT COALESCE(SUM(e.amount_paise), 0) FROM expenses e
                WHERE e.society_id = :s AND NOT e.deleted AND e.expense_date >= :lastMonth AND e.expense_date < :month
                """, p));
        // Matches the expense report: deleted expenses are left out, and the month is the expense date's.
        res.setExpenseTrend(jdbc.query("""
                SELECT m.month::date AS month, COALESCE(SUM(e.amount_paise), 0) AS amount
                FROM generate_series(CAST(:trendStart AS date), CAST(:month AS date), interval '1 month') AS m(month)
                LEFT JOIN expenses e ON e.society_id = :s AND NOT e.deleted
                  AND e.expense_date >= m.month AND e.expense_date < m.month + interval '1 month'
                GROUP BY m.month ORDER BY m.month
                """, p, (rs, i) -> new AdminDashboardResponse.ExpensePoint(
                        rs.getObject("month", LocalDate.class), rs.getLong("amount"))));
        res.setMonthlyBudgetPaise(jdbc.queryForObject("""
                SELECT SUM(c.monthly_budget_paise) FROM expense_categories c
                WHERE c.society_id = :s AND c.monthly_budget_paise IS NOT NULL
                """, p, Long.class));

        // Pending actions.
        res.setBillsNotGenerated(count("""
                SELECT COUNT(*) FROM flats f WHERE f.society_id = :s AND NOT EXISTS (
                  SELECT 1 FROM bills b WHERE b.flat_id = f.id AND b.society_id = :s
                    AND b.billing_month = :month AND b.bill_type = 'MAINTENANCE')
                """, p));
        res.setUnassignedComplaints(count("""
                SELECT COUNT(*) FROM complaints c
                WHERE c.society_id = :s AND c.status IN ('OPEN', 'IN_PROGRESS') AND c.assigned_to IS NULL
                """, p));
        res.setFlaggedPayments(count("""
                SELECT COUNT(*) FROM payments pm WHERE pm.society_id = :s AND pm.status = 'FLAGGED'
                """, p));
        res.setSubmittedPayments(count("""
                SELECT COUNT(*) FROM payment_submissions ps WHERE ps.society_id = :s AND ps.status = 'SUBMITTED'
                """, p));
    }

    private long count(String sql, MapSqlParameterSource p) {
        Long v = jdbc.queryForObject(sql, p, Long.class);
        return v == null ? 0 : v;
    }

    private static long num(Object o) {
        return o == null ? 0 : ((Number) o).longValue();
    }
}
