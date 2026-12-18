package com.apartmentledger.accounting.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static com.apartmentledger.config.rls.TestScopes.asTenant;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.accounting.entity.ExpenseCategory;
import com.apartmentledger.accounting.repository.ExpenseCategoryRepository;
import com.apartmentledger.accounting.service.AccountingScheduler;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.email.EmailSender;
import com.apartmentledger.support.Mail;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** FT2: special charges (MB-004), the trial balance alert (LD-006), expense budgets (EX-004), and who may write. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class BillingLedgerGapsIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ExpenseCategoryRepository categoryRepository;
    @Autowired private AccountingScheduler accountingScheduler;
    @MockBean private EmailSender emailSender;

    private String staff(Tenant t, String role) {
        return "Bearer " + jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of(role), "ADMIN", null);
    }

    private String resident(Tenant t) {
        return "Bearer " + jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT",
                t.flat().getId());
    }

    private JsonNode call(MockHttpServletRequestBuilder req, String auth, String json, int expected) throws Exception {
        if (json != null) req = req.contentType(MediaType.APPLICATION_JSON).content(json);
        String body = mockMvc.perform(req.header("Authorization", auth))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
        return body.isEmpty() ? null : objectMapper.readTree(body);
    }

    private String special(Tenant t, long amount, LocalDate due) {
        return "{\"flatId\":\"" + t.flat().getId() + "\",\"title\":\"Lift repair share\",\"amountPaise\":" + amount
                + ",\"dueDate\":\"" + due + "\"}";
    }

    private long flatReceivable(Tenant t) {
        return asSystem(() -> jdbc.queryForObject("SELECT COALESCE(SUM(CASE WHEN entry_type='DEBIT' THEN amount_paise "
                + "ELSE -amount_paise END), 0) FROM ledger_entries WHERE flat_id = ? AND account_type = 'ACCOUNTS_RECEIVABLE'",
                Long.class, t.flat().getId()));
    }

    // ---- MB-004 special charges ----

    @Test
    void aSpecialChargeDebitsTheFlat_andPayingItClearsIt() throws Exception {
        Tenant t = fixtures.tenant();
        LocalDate due = AppTime.today().plusDays(10);

        JsonNode bill = call(post("/api/v1/admin/accounting/bills/special"), staff(t, "ADMIN"), special(t, 150_000L, due), 200);
        assertEquals("SPECIAL_CHARGE", bill.get("billType").asText());
        assertEquals("Lift repair share", bill.get("description").asText());
        assertEquals("PENDING", bill.get("status").asText());
        UUID billId = UUID.fromString(bill.get("id").asText());

        assertEquals(150_000L, flatReceivable(t), "the flat now owes the charge");
        assertEquals(150_000L, (long) asSystem(() -> jdbc.queryForObject("SELECT amount_paise FROM ledger_entries "
                + "WHERE reference_id = ? AND account_type = 'SPECIAL_CHARGE' AND entry_type = 'CREDIT'", Long.class, billId)));

        call(post("/api/v1/admin/accounting/payments/offline"), staff(t, "ACCOUNTANT"),
                "{\"billId\":\"" + billId + "\",\"amountPaise\":150000,\"paymentMethod\":\"CASH\",\"paymentDate\":\""
                        + AppTime.today() + "\"}", 200);

        assertEquals(0L, flatReceivable(t), "paid off");
        assertEquals("PAID", asSystem(() -> jdbc.queryForObject("SELECT status FROM bills WHERE id = ?", String.class, billId)));
    }

    @Test
    void aFlatCanHaveTwoSpecialChargesInOneMonth_andVoidingOneReversesSpecialCharge() throws Exception {
        Tenant t = fixtures.tenant();
        LocalDate due = AppTime.today().plusDays(5);
        call(post("/api/v1/admin/accounting/bills/special"), staff(t, "ADMIN"), special(t, 10_000L, due), 200);
        JsonNode second = call(post("/api/v1/admin/accounting/bills/special"), staff(t, "ADMIN"), special(t, 20_000L, due), 200);

        call(post("/api/v1/admin/accounting/bills/" + second.get("id").asText() + "/void?reason=raised+twice"),
                staff(t, "ADMIN"), null, 200);

        assertEquals(10_000L, flatReceivable(t));
        long specialIncome = asSystem(() -> jdbc.queryForObject("SELECT COALESCE(SUM(CASE WHEN entry_type='CREDIT' "
                + "THEN amount_paise ELSE -amount_paise END), 0) FROM ledger_entries WHERE society_id = ? "
                + "AND account_type = 'SPECIAL_CHARGE'", Long.class, t.id()));
        assertEquals(10_000L, specialIncome, "the void reversed SPECIAL_CHARGE, not MAINTENANCE_INCOME");
    }

    @Test
    void aSpecialChargeForAnotherSocietysFlatIs404_andAPastDueDateIs400() throws Exception {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        call(post("/api/v1/admin/accounting/bills/special"), staff(a, "ADMIN"), special(b, 10_000L, AppTime.today()), 404);
        call(post("/api/v1/admin/accounting/bills/special"), staff(a, "ADMIN"),
                special(a, 10_000L, AppTime.today().minusDays(1)), 400);
        call(post("/api/v1/admin/accounting/bills/special"), staff(a, "ADMIN"), special(a, 0L, AppTime.today()), 400);
    }

    // ---- V1 no bills before payment details ----

    @Test
    void noBillOfAnyKindUntilPaymentDetailsAreSaved() throws Exception {
        Tenant t = fixtures.tenantWithoutPaymentDetails();
        call(post("/api/v1/admin/settings/billing"), staff(t, "ADMIN"),
                "{\"defaultMaintenancePaise\":250000,\"dueDayOfMonth\":10,\"lateFeeType\":\"FLAT\"}", 200);
        String month = "{\"societyId\":\"" + t.id() + "\",\"billingMonth\":\"" + AppTime.today().withDayOfMonth(1).plusMonths(1) + "\"}";
        String charge = special(t, 10_000L, AppTime.today());

        JsonNode refused = call(post("/api/v1/admin/accounting/bills/generate"), staff(t, "ADMIN"), month, 400);
        assertEquals("PAYMENT_DETAILS_MISSING", refused.get("code").asText());
        refused = call(post("/api/v1/admin/accounting/bills/special"), staff(t, "ADMIN"), charge, 400);
        assertEquals("PAYMENT_DETAILS_MISSING", refused.get("code").asText());
        assertEquals(0L, flatReceivable(t));

        call(put("/api/v1/admin/settings/payment-details"), staff(t, "ADMIN"),
                "{\"bankAccountNumber\":\"123456789012\",\"ifsc\":\"HDFC0001234\"}", 200);
        assertEquals(1, call(post("/api/v1/admin/accounting/bills/generate"), staff(t, "ADMIN"), month, 200)
                .get("created").asInt());
        call(post("/api/v1/admin/accounting/bills/special"), staff(t, "ADMIN"), charge, 200);
    }

    // ---- EX-004 budgets ----

    @Test
    void categoriesShowBudgetUseForThisMonth() throws Exception {
        Tenant t = fixtures.tenant();
        ExpenseCategory category = asSystem(() -> {
            ExpenseCategory c = new ExpenseCategory();
            c.setSocietyId(t.id());
            c.setName("Repairs");
            return categoryRepository.save(c);
        });
        String path = "/api/v1/admin/accounting/expenses/categories/" + category.getId() + "/budget";

        JsonNode set = call(put(path), staff(t, "ACCOUNTANT"), "{\"monthlyBudgetPaise\":100000}", 200);
        assertEquals(0, set.get("budgetUsedPercent").asInt());
        assertEquals(false, set.get("overBudget").asBoolean());

        call(post("/api/v1/admin/accounting/expenses"), staff(t, "ADMIN"), "{\"categoryId\":\"" + category.getId()
                + "\",\"expenseDate\":\"" + AppTime.today() + "\",\"amountPaise\":150000,\"description\":\"Pump\"}", 200);

        JsonNode categories = call(get("/api/v1/admin/accounting/expenses/categories"), staff(t, "AUDITOR"), null, 200);
        JsonNode repairs = null;
        for (JsonNode c : categories) if (c.get("id").asText().equals(category.getId().toString())) repairs = c;
        org.junit.jupiter.api.Assertions.assertNotNull(repairs, "the category is listed");
        assertEquals(150, repairs.get("budgetUsedPercent").asInt());
        assertEquals(true, repairs.get("overBudget").asBoolean());
        assertEquals(150_000L, repairs.get("spentThisMonthPaise").asLong());

        call(put(path), staff(t, "ADMIN"), "{\"monthlyBudgetPaise\":0}", 400);
        JsonNode cleared = call(put(path), staff(t, "ADMIN"), "{\"monthlyBudgetPaise\":null}", 200);
        assertEquals(true, cleared.get("budgetUsedPercent").isNull());
    }

    // ---- who may write ----

    @ParameterizedTest(name = "{0} cannot write")
    @ValueSource(strings = {"AUDITOR", "RESIDENT"})
    void auditorsAndResidentsCannotWrite(String role) throws Exception {
        Tenant t = fixtures.tenant();
        String auth = "RESIDENT".equals(role) ? resident(t) : staff(t, role);
        UUID any = UUID.randomUUID();
        call(post("/api/v1/admin/accounting/bills/special"), auth, special(t, 10_000L, AppTime.today()), 403);
        call(put("/api/v1/admin/accounting/expenses/categories/" + any + "/budget"), auth, "{\"monthlyBudgetPaise\":1}", 403);
        call(post("/api/v1/admin/accounting/payments/" + any + "/confirm"), auth, null, 403);
        call(post("/api/v1/admin/accounting/payments/" + any + "/reject"), auth, "{\"note\":\"dup\"}", 403);
        call(get("/api/v1/admin/accounting/payments/flagged"), auth, null, "RESIDENT".equals(role) ? 403 : 200);
    }

    // ---- LD-006 trial balance alert ----

    @Test
    void anUnbalancedLedgerAlertsTheCommitteeOncePerDay() {
        Tenant t = fixtures.tenant();
        // A lone debit: the books no longer balance (by Rs. 12.34).
        asSystem(() -> jdbc.update("INSERT INTO ledger_entries (society_id, account_type, entry_type, amount_paise, "
                + "description, reference_type) VALUES (?, 'BANK', 'DEBIT', 1234, 'forced imbalance', 'JOURNAL')", t.id()));

        asTenant(t.id(), () -> {
            accountingScheduler.checkTrialBalance(t.id());
            accountingScheduler.checkTrialBalance(t.id());
            return null;
        });

        int alerts = asSystem(() -> jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE user_id = ? "
                + "AND type = 'TRIAL_BALANCE_ALERT'", Integer.class, t.admin().getId()));
        assertEquals(1, alerts);
        verify(emailSender, times(1)).send(Mail.mail(t.admin().getEmail(), null, "12.34"));
    }

    @Test
    void aBalancedLedgerSendsNothing() {
        Tenant t = fixtures.tenant();
        asTenant(t.id(), () -> {
            accountingScheduler.checkTrialBalance(t.id());
            return null;
        });
        assertEquals(0, (int) asSystem(() -> jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE user_id = ? "
                + "AND type = 'TRIAL_BALANCE_ALERT'", Integer.class, t.admin().getId())));
    }
}
