package com.apartmentledger.accounting.service;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static com.apartmentledger.config.rls.TestScopes.asTenant;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.apartmentledger.common.AppTime;
import com.apartmentledger.operations.email.EmailSender;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** W3: recurring expenses against the real schema, whose foreign keys a mocked repository cannot check. */
@SpringBootTest
@Import(ItFixtures.class)
class RecurringExpenseIT extends PostgresRedisIT {

    private static final String MONTHLY = "0 0 0 5 * *"; // midnight IST on the 5th

    @Autowired private RecurringExpenseService service;
    @Autowired private CommitteeAlerts alerts;
    @Autowired private ItFixtures fixtures;
    @Autowired private JdbcTemplate jdbc;
    @MockBean private EmailSender emailSender;

    @AfterEach
    void realClock() {
        AppTime.useSystemClock();
    }

    private static void at(LocalDate day) {
        AppTime.useClock(Clock.fixed(day.atTime(1, 0).atZone(AppTime.ZONE).toInstant(), AppTime.ZONE));
    }

    private UUID template(Tenant t, String cron, LocalDate due, UUID createdBy) {
        UUID category = asSystem(() -> jdbc.queryForObject("INSERT INTO expense_categories (society_id, name) VALUES (?, ?) RETURNING id",
                UUID.class, t.id(), "Security " + UUID.randomUUID()));
        return asSystem(() -> jdbc.queryForObject("INSERT INTO recurring_expense_templates (society_id, category_id, title, "
                        + "amount_paise, cron_expression, next_run_at, created_by) VALUES (?, ?, 'Guard salary', 1500000, ?, ?, ?) RETURNING id",
                UUID.class, t.id(), category, cron, due.atStartOfDay(AppTime.ZONE).toOffsetDateTime(), createdBy));
    }

    private int run(Tenant t) {
        return asTenant(t.id(), () -> service.generateRecurringExpensesForSociety(t.id()));
    }

    private List<Map<String, Object>> expenses(UUID template) {
        return asSystem(() -> jdbc.queryForList("SELECT * FROM expenses WHERE recurring_template_id = ?", template));
    }

    private Map<String, Object> reload(UUID template) {
        return asSystem(() -> jdbc.queryForMap("SELECT *, (next_run_at AT TIME ZONE 'Asia/Kolkata')::date AS next_day "
                + "FROM recurring_expense_templates WHERE id = ?", template));
    }

    private int notifications(Tenant t, String type) {
        return asSystem(() -> jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? AND type = ?",
                Integer.class, t.admin().getId(), type));
    }

    @Test
    void aDueTemplatePostsOneExpenseWithItsLedgerPair_datedTheDayItWasDue() {
        Tenant t = fixtures.tenant();
        // Due in August; the job only runs in September.
        at(LocalDate.of(2026, 9, 2));
        UUID template = template(t, MONTHLY, LocalDate.of(2026, 8, 5), t.admin().getId());

        assertEquals(0, run(t));
        assertEquals(0, run(t));

        List<Map<String, Object>> expenses = expenses(template);
        assertEquals(1, expenses.size(), "the second run posts nothing");
        assertEquals("2026-08-05", expenses.get(0).get("expense_date").toString());
        assertEquals(t.admin().getId(), expenses.get(0).get("created_by"));
        assertEquals(List.of("BANK CREDIT 1500000", "EXPENSE DEBIT 1500000"), asSystem(() -> jdbc.queryForList(
                "SELECT account_type || ' ' || entry_type || ' ' || amount_paise FROM ledger_entries WHERE reference_id = ? ORDER BY 1",
                String.class, expenses.get(0).get("id"))));
        assertEquals("2026-09-05", reload(template).get("next_day").toString());
    }

    @Test
    void runsMissedWhileTheJobWasDownArePostedOnTheirOwnDays() {
        Tenant t = fixtures.tenant();
        at(LocalDate.of(2026, 9, 6));
        UUID template = template(t, MONTHLY, LocalDate.of(2026, 7, 5), t.admin().getId());

        assertEquals(0, run(t));

        assertEquals(List.of("2026-07-05", "2026-08-05", "2026-09-05"),
                expenses(template).stream().map(e -> e.get("expense_date").toString()).sorted().toList());
        assertEquals("2026-10-05", reload(template).get("next_day").toString());
    }

    @Test
    void withoutASuperAdmin_anotherActiveAdminIsTheAuthor() {
        Tenant t = fixtures.tenant();
        UUID template = template(t, MONTHLY, AppTime.today().minusDays(1), t.admin().getId());
        asSystem(() -> jdbc.update("UPDATE admins SET status = 'INACTIVE' WHERE id = ?", t.admin().getId()));
        UUID treasurer = asSystem(() -> jdbc.queryForObject("INSERT INTO admins (society_id, full_name, email, mobile, password_hash, role, status) "
                + "VALUES (?, 'Ravi', ?, '9000000002', 'hash', 'ACCOUNTANT', 'ACTIVE') RETURNING id", UUID.class, t.id(), UUID.randomUUID() + "@it.test"));

        assertEquals(0, run(t));

        assertEquals(treasurer, expenses(template).get(0).get("created_by"));
    }

    @Test
    void whenItsAuthorHasLeft_theOldestActiveSuperAdminIsTheAuthor() {
        Tenant t = fixtures.tenant();
        UUID template = template(t, MONTHLY, AppTime.today().minusDays(1), t.admin().getId());
        asSystem(() -> jdbc.update("UPDATE admins SET status = 'INACTIVE' WHERE id = ?", t.admin().getId()));
        assertEquals(1, run(t), "nobody to post as");
        assertTrue(expenses(template).isEmpty());

        UUID chief = asSystem(() -> jdbc.queryForObject("INSERT INTO admins (society_id, full_name, email, mobile, password_hash, role, status) "
                + "VALUES (?, 'Asha Rao', ?, '9000000001', 'hash', 'SUPER_ADMIN', 'ACTIVE') RETURNING id", UUID.class, t.id(), UUID.randomUUID() + "@it.test"));
        assertEquals(0, run(t));
        Map<String, Object> expense = expenses(template).get(0);
        assertEquals(chief, expense.get("created_by"));
        assertTrue(expense.get("description").toString().contains("posted as Asha Rao"));
        assertEquals(0, reload(template).get("failed_nights"));
    }

    @Test
    void aBrokenTemplateLeavesNothingBehind_doesNotTouchOthers_andIsSwitchedOffAfterThreeNights() {
        Tenant t = fixtures.tenant();
        LocalDate day = LocalDate.of(2026, 9, 6);
        at(day);
        UUID broken = template(t, "not a schedule", day.minusDays(1), t.admin().getId());
        UUID fine = template(t, MONTHLY, day.minusDays(1), t.admin().getId());

        assertEquals(1, run(t));
        assertEquals(1, run(t));
        assertEquals(1, expenses(fine).size());
        assertTrue(expenses(broken).isEmpty(), "its expense is rolled back with the failure");
        assertEquals(1, reload(broken).get("failed_nights"), "twice in one night counts once");

        at(day.plusDays(1));
        run(t);
        assertEquals(true, reload(broken).get("is_active"));
        assertEquals(0, notifications(t, "RECURRING_EXPENSE_STOPPED"));
        at(day.plusDays(2));
        run(t);
        assertEquals(false, reload(broken).get("is_active"));
        assertEquals(1, notifications(t, "RECURRING_EXPENSE_STOPPED"));
        at(day.plusDays(3));
        assertEquals(0, run(t));
    }

    @Test
    void aFailedJobIsReportedOncePerDay() {
        Tenant t = fixtures.tenant();
        LocalDate day = LocalDate.of(2026, 9, 6);
        for (int night = 0; night < 2; night++) {
            at(day.plusDays(night));
            for (int i = 0; i < 2; i++) {
                asTenant(t.id(), () -> {
                    alerts.jobFailed(t.id(), "LATE_FEE_RUN_FAILED", "late fee run");
                    return null;
                });
            }
        }
        assertEquals(2, notifications(t, "LATE_FEE_RUN_FAILED"));
    }
}
