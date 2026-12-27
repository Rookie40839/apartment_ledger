package com.apartmentledger.accounting.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Typing mistakes in an expense or an offline payment are refused before they reach the ledger. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class MoneyInputIT extends PostgresRedisIT {

    private static final String BASE = "/api/v1/admin/accounting";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbc;

    private Tenant t;
    private UUID category;

    @BeforeEach
    void setUp() {
        t = fixtures.tenant();
        category = category(t);
    }

    private UUID category(Tenant of) {
        return asSystem(() -> jdbc.queryForObject("INSERT INTO expense_categories (society_id, name) VALUES (?, 'Repairs') RETURNING id",
                UUID.class, of.id()));
    }

    private ResultActions send(String path, String body) throws Exception {
        String token = jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("ADMIN"), "ADMIN", null);
        return mockMvc.perform(post(BASE + path).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String expense(Object category, Object date, Object amount, String description) {
        return "{\"categoryId\":" + quoted(category) + ",\"expenseDate\":" + quoted(date) + ",\"amountPaise\":" + amount
                + ",\"description\":\"" + description + "\"}";
    }

    private static String quoted(Object value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    @Test
    void anExpenseNeedsAnAmountADateUpToTodayAReasonAndTheSocietysOwnCategory() throws Exception {
        LocalDate today = AppTime.today();
        for (String bad : List.of(
                expense(category, today, null, "Pump"),
                expense(category, today, 0, "Pump"),
                expense(category, today, -5, "Pump"),
                expense(category, null, 100, "Pump"),
                expense(category, today.plusDays(1), 100, "Pump"),
                expense(category, today, 100, " "),
                expense(null, today, 100, "Pump"),
                expense(category(fixtures.tenant()), today, 100, "Pump"))) {
            send("/expenses", bad).andExpect(status().isBadRequest());
        }
        assertEquals(0, asSystem(() -> jdbc.queryForObject("SELECT count(*)::int FROM ledger_entries WHERE society_id = ?",
                Integer.class, t.id())));
        send("/expenses", expense(category, today, 100, "Pump")).andExpect(status().isOk());
    }

    @Test
    void anOfflinePaymentDatedYearsBeforeItsBillIsRefused() throws Exception {
        LocalDate month = AppTime.today().withDayOfMonth(1);
        Bill bill = fixtures.bill(t, 100_000, month);
        String body = "{\"billId\":\"" + bill.getId() + "\",\"amountPaise\":100000,\"paymentMethod\":\"CASH\",\"paymentDate\":\"%s\"}";

        send("/payments/offline", body.formatted("2001-01-01")).andExpect(status().isBadRequest());
        assertEquals("PENDING", fixtures.reload(bill).getStatus());

        send("/payments/offline", body.formatted(month.minusDays(180))).andExpect(status().isOk()); // paid in advance: still fine
        assertEquals("PAID", fixtures.reload(bill).getStatus());
    }
}
