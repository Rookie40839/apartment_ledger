package com.apartmentledger.accounting.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.email.EmailSender;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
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

/** Every action that moves money, or changes who can, leaves a row saying who did it, to what and why. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class MoneyActionsAuditIT extends PostgresRedisIT {

    private static final String ADMIN = "/api/v1/admin/accounting";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbc;
    @MockBean private EmailSender emailSender;

    private String ok(Tenant t, MockHttpServletRequestBuilder request, String body) throws Exception {
        request.header("Authorization", "Bearer "
                + jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("SUPER_ADMIN"), "ADMIN", null));
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        return mockMvc.perform(request).andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void eachActionIsInTheLogWithItsRecord() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 100_000, AppTime.today().withDayOfMonth(1).minusMonths(1));
        String category = asSystem(() -> jdbc.queryForObject(
                "INSERT INTO expense_categories (society_id, name) VALUES (?, 'Water') RETURNING id::text", String.class, t.id()));

        ok(t, post(ADMIN + "/payments/offline"), """
                {"billId":"%s","amountPaise":1000,"paymentMethod":"CASH","paymentDate":"%s"}""".formatted(bill.getId(), AppTime.today()));
        ok(t, post(ADMIN + "/bills/" + bill.getId() + "/void").param("reason", "wrong flat"), null);
        ok(t, post(ADMIN + "/advances/refund"), """
                {"flatId":"%s","amountPaise":400,"note":"paid by cheque"}""".formatted(t.flat().getId()));
        String expense = JsonPath.read(ok(t, post(ADMIN + "/expenses"), """
                {"categoryId":"%s","expenseDate":"%s","amountPaise":500,"description":"x"}""".formatted(category, AppTime.today())), "$.id");
        ok(t, delete(ADMIN + "/expenses/" + expense).param("reason", "typo"), null);
        ok(t, post(ADMIN + "/journal"), """
                {"debitAccountType":"MANUAL","creditAccountType":"BANK","amountPaise":1000,"description":"x"}""");
        ok(t, post("/api/v1/admin/settings/billing"), "{\"defaultMaintenancePaise\":100000,\"dueDayOfMonth\":5,\"lateFeeType\":\"FLAT\",\"lateFeeValuePaise\":0}");
        ok(t, put("/api/v1/admin/flats/" + t.flat().getId() + "/residents/" + t.resident().getId() + "/deactivate"), null);

        List<Map<String, Object>> rows = asSystem(() -> jdbc.queryForList(
                "SELECT action, actor_id, record_type, record_id::text, new_value::text FROM audit_log WHERE society_id = ? ORDER BY created_at", t.id()));
        assertEquals(List.of("RECORD_OFFLINE_PAYMENT", "VOID_BILL", "RECORD_REFUND", "RECORD_EXPENSE", "DELETE_EXPENSE",
                "RECORD_JOURNAL", "UPDATE_BILLING_SETTINGS", "DEACTIVATE_RESIDENT"), rows.stream().map(r -> r.get("action")).toList());
        assertTrue(rows.stream().allMatch(r -> t.admin().getId().equals(r.get("actor_id"))));

        assertEquals("Bill", rows.get(1).get("record_type"));
        assertEquals(bill.getId().toString(), rows.get(1).get("record_id"));
        assertTrue(rows.get(1).get("new_value").toString().contains("wrong flat"));
        assertTrue(rows.get(2).get("new_value").toString().contains("400"));
        assertEquals(expense, rows.get(4).get("record_id"));
        assertEquals("Resident", rows.get(7).get("record_type"));
        assertEquals(t.resident().getId().toString(), rows.get(7).get("record_id"));
    }
}
