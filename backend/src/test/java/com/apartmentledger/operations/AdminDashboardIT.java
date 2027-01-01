package com.apartmentledger.operations;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** DS4 (ADM-01): the admin dashboard's SQL figures against seeded rows, with exact numbers. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class AdminDashboardIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbc;

    private ResultActions dashboard(Tenant t) throws Exception {
        String token = jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("ADMIN"), "ADMIN", null);
        return mockMvc.perform(get("/api/v1/dashboard/admin").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private UUID flat(Tenant t, String number) {
        UUID id = UUID.randomUUID();
        asSystem(() -> jdbc.update("INSERT INTO flats (id, society_id, flat_number, block, floor, status) VALUES (?,?,?,?,?,?)",
                id, t.id(), number, "A", 1, "OCCUPIED"));
        return id;
    }

    private UUID bill(Tenant t, UUID flatId, LocalDate month, String type, long total, long paid, String status, LocalDate due) {
        UUID id = UUID.randomUUID();
        asSystem(() -> jdbc.update("""
                INSERT INTO bills (id, society_id, flat_id, apt_code, billing_month, base_amount_paise, total_paise,
                  amount_paid_paise, status, due_date, bill_type, created_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?)""",
                id, t.id(), flatId, t.resident().getAptCode(), month, total, total, paid, status, due, type, t.admin().getId()));
        return id;
    }

    private UUID category(Tenant t, Long budget) {
        UUID id = UUID.randomUUID();
        asSystem(() -> jdbc.update("INSERT INTO expense_categories (id, society_id, name, monthly_budget_paise) VALUES (?,?,?,?)",
                id, t.id(), "Cat " + id.toString().substring(0, 6), budget));
        return id;
    }

    private void expense(Tenant t, UUID category, LocalDate date, long amount, boolean deleted) {
        asSystem(() -> jdbc.update("""
                INSERT INTO expenses (id, society_id, category_id, expense_date, amount_paise, description, deleted, created_by)
                VALUES (?,?,?,?,?,?,?,?)""",
                UUID.randomUUID(), t.id(), category, date, amount, "x", deleted, t.admin().getId()));
    }

    private void complaint(Tenant t, UUID categoryId, String status, boolean assigned) {
        asSystem(() -> jdbc.update("""
                INSERT INTO complaints (id, society_id, ticket_id, resident_id, apt_code, flat_id, category_id, title,
                  description, status, assigned_to)
                VALUES (?,?,?,?,?,?,?,?,?,?,?)""",
                UUID.randomUUID(), t.id(), "TKT-" + UUID.randomUUID().toString().substring(0, 8), t.resident().getId(),
                t.resident().getAptCode(), t.flat().getId(), categoryId, "t", "d", status, assigned ? t.admin().getId() : null));
    }

    private void payment(Tenant t, UUID billId, UUID flatId, String status) {
        asSystem(() -> jdbc.update("""
                INSERT INTO payments (id, society_id, bill_id, flat_id, apt_code, amount_paise, payment_method, payment_date, status)
                VALUES (?,?,?,?,?,?,?,?,?)""",
                UUID.randomUUID(), t.id(), billId, flatId, t.resident().getAptCode(), 1000L, "CASH", AppTime.today(), status));
    }

    @Test
    void everyFigureMatchesTheSeededRows_andAnotherSocietyIsNotCounted() throws Exception {
        Tenant t = fixtures.tenant();
        LocalDate today = AppTime.today();
        LocalDate m = today.withDayOfMonth(1);
        UUID f1 = t.flat().getId();
        UUID f2 = flat(t, "102");
        UUID f3 = flat(t, "103");

        bill(t, f1, m, "MAINTENANCE", 300000, 100000, "PARTIALLY_PAID", today.plusDays(5));   // this month, not due
        UUID paidBill = bill(t, f2, m, "MAINTENANCE", 300000, 300000, "PAID", today.plusDays(5));
        bill(t, f3, m, "SPECIAL_CHARGE", 50000, 0, "PENDING", today.minusDays(1));             // 1 day late
        bill(t, f1, m.minusMonths(1), "MAINTENANCE", 250000, 0, "OVERDUE", today.minusDays(10));  // 0-30
        bill(t, f2, m.minusMonths(2), "MAINTENANCE", 200000, 50000, "PARTIALLY_PAID", today.minusDays(45)); // 31-60
        bill(t, f3, m.minusMonths(3), "MAINTENANCE", 100000, 0, "OVERDUE", today.minusDays(75));  // 61-90
        bill(t, f1, m.minusMonths(4), "MAINTENANCE", 999999, 0, "VOID", today.minusDays(100));    // never counts
        bill(t, f3, m.minusMonths(5), "MAINTENANCE", 120000, 20000, "OVERDUE", today.minusDays(120)); // 90+

        UUID c1 = category(t, 500000L);
        category(t, 300000L);
        UUID c3 = category(t, null);
        expense(t, c1, m, 200000, false);
        expense(t, c3, today, 150000, false);
        expense(t, c1, today, 99999, true);                   // deleted
        expense(t, c1, m.minusMonths(1), 120000, false);      // last month
        expense(t, c1, m.minusDays(1), 3000, false);          // last day of last month
        expense(t, c3, m.minusMonths(5), 70000, false);       // the oldest month shown
        expense(t, c3, m.minusMonths(5).minusDays(1), 88888, false); // a day too old

        UUID cc = asSystem(() -> {
            UUID id = UUID.randomUUID();
            jdbc.update("INSERT INTO complaint_categories (id, society_id, name) VALUES (?,?,?)", id, t.id(), "Plumbing");
            return id;
        });
        complaint(t, cc, "OPEN", false);
        complaint(t, cc, "IN_PROGRESS", false);
        complaint(t, cc, "IN_PROGRESS", true);
        complaint(t, cc, "RESOLVED", false);

        payment(t, paidBill, f2, "FLAGGED");
        payment(t, paidBill, f2, "FLAGGED");
        payment(t, paidBill, f2, "CONFIRMED");

        // A second society with its own late bill, flagged payment and expense.
        Tenant other = fixtures.tenant();
        UUID otherBill = bill(other, other.flat().getId(), m.minusMonths(1), "MAINTENANCE", 777700, 0, "OVERDUE", today.minusDays(20));
        payment(other, otherBill, other.flat().getId(), "FLAGGED");
        expense(other, category(other, 100L), today, 5555, false);

        dashboard(t)
                .andExpect(jsonPath("$.monthBilledPaise").value(650000))
                .andExpect(jsonPath("$.monthCollectedPaise").value(400000))
                .andExpect(jsonPath("$.flatsBehind").value(3))
                .andExpect(jsonPath("$.ageing.days0to30").value(300000))
                .andExpect(jsonPath("$.ageing.days31to60").value(150000))
                .andExpect(jsonPath("$.ageing.days61to90").value(100000))
                .andExpect(jsonPath("$.ageing.days90plus").value(100000))
                .andExpect(jsonPath("$.collectionTrend", hasSize(6)))
                .andExpect(jsonPath("$.collectionTrend[0].month").value(m.minusMonths(5).toString()))
                .andExpect(jsonPath("$.collectionTrend[0].expectedPaise").value(120000))
                .andExpect(jsonPath("$.collectionTrend[0].collectedPaise").value(20000))
                .andExpect(jsonPath("$.collectionTrend[1].expectedPaise").value(0)) // only a void bill
                .andExpect(jsonPath("$.collectionTrend[2].expectedPaise").value(100000))
                .andExpect(jsonPath("$.collectionTrend[3].expectedPaise").value(200000))
                .andExpect(jsonPath("$.collectionTrend[3].collectedPaise").value(50000))
                .andExpect(jsonPath("$.collectionTrend[4].expectedPaise").value(250000))
                .andExpect(jsonPath("$.collectionTrend[5].month").value(m.toString()))
                .andExpect(jsonPath("$.collectionTrend[5].expectedPaise").value(650000))
                .andExpect(jsonPath("$.collectionTrend[5].collectedPaise").value(400000))
                .andExpect(jsonPath("$.expensesThisMonthPaise").value(350000))
                .andExpect(jsonPath("$.expensesLastMonthPaise").value(123000))
                .andExpect(jsonPath("$.expenseTrend", hasSize(6)))
                .andExpect(jsonPath("$.expenseTrend[0].month").value(m.minusMonths(5).toString()))
                .andExpect(jsonPath("$.expenseTrend[0].amountPaise").value(70000))
                .andExpect(jsonPath("$.expenseTrend[1].amountPaise").value(0))
                .andExpect(jsonPath("$.expenseTrend[4].amountPaise").value(123000))
                .andExpect(jsonPath("$.expenseTrend[5].month").value(m.toString()))
                .andExpect(jsonPath("$.expenseTrend[5].amountPaise").value(350000))
                .andExpect(jsonPath("$.monthlyBudgetPaise").value(800000))
                .andExpect(jsonPath("$.billsNotGenerated").value(1))
                .andExpect(jsonPath("$.unassignedComplaints").value(2))
                .andExpect(jsonPath("$.flaggedPayments").value(2))
                // The original five fields are unchanged.
                .andExpect(jsonPath("$.totalFlats").value(3))
                .andExpect(jsonPath("$.totalOverdueAmount").value(300000 + 150000 + 100000 + 100000));

        dashboard(other)
                .andExpect(jsonPath("$.monthBilledPaise").value(0))
                .andExpect(jsonPath("$.flatsBehind").value(1))
                .andExpect(jsonPath("$.ageing.days0to30").value(777700))
                .andExpect(jsonPath("$.flaggedPayments").value(1))
                .andExpect(jsonPath("$.expensesThisMonthPaise").value(5555))
                .andExpect(jsonPath("$.monthlyBudgetPaise").value(100))
                .andExpect(jsonPath("$.unassignedComplaints").value(0));
    }

    @Test
    void aNewSocietyHasZeros_sixEmptyMonths_andNoBudget() throws Exception {
        Tenant t = fixtures.tenant();
        dashboard(t)
                .andExpect(jsonPath("$.monthBilledPaise").value(0))
                .andExpect(jsonPath("$.collectionTrend", hasSize(6)))
                .andExpect(jsonPath("$.collectionTrend[5].expectedPaise").value(0))
                .andExpect(jsonPath("$.expenseTrend", hasSize(6)))
                .andExpect(jsonPath("$.expenseTrend[5].amountPaise").value(0))
                .andExpect(jsonPath("$.ageing.days90plus").value(0))
                .andExpect(jsonPath("$.monthlyBudgetPaise").value(nullValue()))
                .andExpect(jsonPath("$.billsNotGenerated").value(1)) // the one flat has no bill yet
                .andExpect(jsonPath("$.flaggedPayments").value(0));
    }

    @Test
    void everyFlatHasItsPaymentState_forStaffOfThatSocietyOnly() throws Exception {
        Tenant t = fixtures.tenant();
        Tenant other = fixtures.tenant();
        LocalDate today = AppTime.today();
        LocalDate m = today.withDayOfMonth(1);
        UUID paid = flat(t, "201");
        UUID due = flat(t, "202");
        UUID behind = flat(t, "203");
        UUID paidButOldDebt = flat(t, "204");
        UUID onlyVoid = flat(t, "205");
        bill(t, paid, m, "MAINTENANCE", 300000, 300000, "PAID", today.minusDays(1));
        bill(t, due, m, "MAINTENANCE", 300000, 100000, "PARTIALLY_PAID", today);
        bill(t, behind, m, "MAINTENANCE", 300000, 0, "OVERDUE", today.minusDays(1));
        bill(t, paidButOldDebt, m, "MAINTENANCE", 300000, 300000, "PAID", today.plusDays(5));
        bill(t, paidButOldDebt, m.minusMonths(3), "MAINTENANCE", 300000, 0, "OVERDUE", today.minusDays(80));
        bill(t, onlyVoid, m, "MAINTENANCE", 300000, 0, "VOID", today.minusDays(1));

        String staff = jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("AUDITOR"), "ADMIN", null);
        ResultActions r = mockMvc.perform(get("/api/v1/dashboard/admin/flats").header("Authorization", "Bearer " + staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(6)))
                .andExpect(jsonPath("$[?(@.flatId=='" + other.flat().getId() + "')]", hasSize(0)));
        for (var e : java.util.Map.of(paid, "PAID", due, "DUE", behind, "BEHIND", paidButOldDebt, "BEHIND",
                onlyVoid, "NO_BILL", t.flat().getId(), "NO_BILL").entrySet()) {
            r.andExpect(jsonPath("$[?(@.flatId=='" + e.getKey() + "' && @.state=='" + e.getValue() + "')]", hasSize(1)));
        }
        r.andExpect(jsonPath("$[?(@.label=='A-201' && @.aptCode=='" + t.resident().getAptCode() + "')]", hasSize(1)));

        String resident = jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT", t.flat().getId());
        mockMvc.perform(get("/api/v1/dashboard/admin/flats").header("Authorization", "Bearer " + resident))
                .andExpect(status().isForbidden());
    }
}
