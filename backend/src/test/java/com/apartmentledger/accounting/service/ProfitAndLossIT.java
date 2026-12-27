package com.apartmentledger.accounting.service;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static com.apartmentledger.config.rls.TestScopes.asTenant;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.apartmentledger.accounting.dto.ExpenseRequest;
import com.apartmentledger.accounting.dto.ProfitAndLossResponse;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** W7: income and expenditure counts a bill in its month and an expense on its date, not on the day they were typed in. */
@SpringBootTest
@Import(ItFixtures.class)
class ProfitAndLossIT extends PostgresRedisIT {

    private static final LocalDate MARCH = LocalDate.of(2026, 3, 1);

    @Autowired private ItFixtures fixtures;
    @Autowired private LedgerService ledger;
    @Autowired private ExpenseService expenses;
    @Autowired private ReportService reports;
    @Autowired private BillingService billing;
    @Autowired private JdbcTemplate jdbc;
    private Tenant t;
    private UUID category;

    @BeforeEach
    void setUp() {
        t = fixtures.tenant();
        category = UUID.randomUUID();
        asSystem(() -> jdbc.update("INSERT INTO expense_categories (id, society_id, name) VALUES (?, ?, 'Repairs')", category, t.id()));
    }

    private ProfitAndLossResponse pnl(LocalDate from, LocalDate to) {
        return asTenant(t.id(), () -> ledger.getProfitAndLoss(t.id(), from, to));
    }

    private ProfitAndLossResponse pnl(LocalDate month) {
        return pnl(month, month.plusMonths(1).minusDays(1));
    }

    private UUID expense(LocalDate date, long amount) {
        ExpenseRequest r = new ExpenseRequest();
        r.setSocietyId(t.id());
        r.setCategoryId(category);
        r.setExpenseDate(date);
        r.setAmountPaise(amount);
        r.setVendor("Vendor");
        r.setDescription("Pump");
        return asTenant(t.id(), () -> expenses.recordExpense(r, t.admin().getId()).getId());
    }

    private void post(String account, String type, long amount, String reference, UUID id) {
        asTenant(t.id(), () -> ledger.recordEntry(t.id(), null, null, account, type, amount, "test", reference, id, null));
    }

    @Test
    void aBackDatedExpenseCountsOnItsDate_andMatchesTheExpenseReport() {
        expense(MARCH.plusDays(30), 70_000);
        expense(MARCH.plusMonths(1), 5_000);
        UUID wrong = expense(MARCH.plusDays(4), 900);
        asTenant(t.id(), () -> {
            expenses.softDeleteExpense(t.id(), wrong, t.admin().getId(), "typed twice");
            return null;
        });

        for (LocalDate month : new LocalDate[] {MARCH, MARCH.plusMonths(1), LocalDate.now().withDayOfMonth(1)}) {
            LocalDate end = month.plusMonths(1).minusDays(1);
            long report = asTenant(t.id(), () -> reports.getExpenseReport(t.id(), month, end, null)).totalPaise();
            assertEquals(report, pnl(month).totalExpensePaise(), "month " + month);
        }
        assertEquals(70_000, pnl(MARCH).totalExpensePaise());
    }

    @Test
    void incomeCountsInTheMonthOfTheBill_andAVoidCancelsItThere() {
        Bill march = fixtures.bill(t, 300_000, MARCH);
        Bill gone = fixtures.bill(t, 100_000, MARCH.plusMonths(1));
        for (Bill b : new Bill[] {march, gone}) {
            post("ACCOUNTS_RECEIVABLE", "DEBIT", b.getBaseAmountPaise(), "BILL", b.getId());
            post("MAINTENANCE_INCOME", "CREDIT", b.getBaseAmountPaise(), "BILL", b.getId());
        }
        post("LATE_FEE", "CREDIT", 5_000, "BILL", march.getId());
        asTenant(t.id(), () -> {
            billing.voidBill(t.id(), gone.getId(), "wrong flat", t.admin().getId());
            return null;
        });

        assertEquals(Map.of("MAINTENANCE_INCOME", 300_000L, "LATE_FEE", 5_000L), pnl(MARCH).incomeBreakdownPaise());
        assertEquals(305_000, pnl(MARCH).netSurplusPaise());
        assertEquals(0, pnl(MARCH.plusMonths(1)).totalIncomePaise());
        assertEquals(0, pnl(LocalDate.now().withDayOfMonth(1)).totalIncomePaise(), "nothing lands in the month it was typed in");
    }

    /** The balance sheet's surplus counts the MANUAL account, so this report must too or the two disagree. */
    @Test
    void theManualAccountCounts_asIncomeWhenInCreditAndAsACostWhenInDebit() {
        LocalDate today = com.apartmentledger.common.AppTime.today();
        post("MANUAL", "CREDIT", 900, "JOURNAL", UUID.randomUUID());
        assertEquals(Map.of("MANUAL", 900L), pnl(today, today).incomeBreakdownPaise());
        post("MANUAL", "DEBIT", 1_400, "JOURNAL", UUID.randomUUID());
        assertEquals(Map.of("MANUAL", 500L), pnl(today, today).expenseBreakdownPaise());
        assertEquals(-500, pnl(today, today).netSurplusPaise());
        assertEquals(asTenant(t.id(), () -> ledger.getBalanceSheet(t.id())).liabilitiesAndEquityPaise().get("RETAINED_SURPLUS"),
                pnl(today, today).netSurplusPaise());
    }

    @Test
    void aJournalCountsOnTheIndianDayItWasEntered_andOnlyInItsOwnSociety() {
        UUID journal = UUID.randomUUID();
        asSystem(() -> jdbc.update("INSERT INTO ledger_entries (society_id, account_type, entry_type, amount_paise, description,"
                + " reference_type, reference_id, created_at) VALUES (?, 'MAINTENANCE_INCOME', 'CREDIT', 40000, 'hall rent',"
                + " 'JOURNAL', ?, TIMESTAMPTZ '2026-03-01 01:00:00+05:30')", t.id(), journal)); // 28 February in UTC

        assertEquals(40_000, pnl(MARCH, MARCH).totalIncomePaise());
        assertEquals(0, pnl(MARCH.minusDays(1), MARCH.minusDays(1)).totalIncomePaise());
        Tenant other = fixtures.tenant();
        assertEquals(0, asTenant(other.id(), () -> ledger.getProfitAndLoss(other.id(), MARCH, MARCH)).totalIncomePaise());
    }
}
