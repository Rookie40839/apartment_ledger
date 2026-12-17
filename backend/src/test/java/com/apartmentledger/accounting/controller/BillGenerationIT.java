package com.apartmentledger.accounting.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static com.apartmentledger.config.rls.TestScopes.asTenant;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.apartmentledger.accounting.service.AccountingScheduler;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.service.SesEmailService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

/** W5 on real PostgreSQL. "Today" is 5 June 2026 IST and bills are due on the 10th. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class BillGenerationIT extends PostgresRedisIT {

    private static final String BILLS = "/api/v1/admin/accounting/bills";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private AccountingScheduler scheduler;
    @MockBean private SesEmailService sesEmailService;

    private Tenant t;
    private String token;

    /** The token is checked against the real clock, so only the society's calendar moves. */
    private static void today(String day) {
        AppTime.useClock(Clock.fixed(LocalDate.parse(day).atTime(10, 0).atZone(AppTime.ZONE).toInstant(), AppTime.ZONE));
    }

    @BeforeEach
    void society() {
        today("2026-06-05");
        t = fixtures.tenant();
        asSystem(() -> jdbc.update("INSERT INTO billing_config (society_id, default_maintenance_paise, due_day_of_month, late_fee_type, "
                + "late_fee_value_paise) VALUES (?, 250000, 10, 'FLAT', 5000)", t.id()));
        token = "Bearer " + jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("ADMIN"), "ADMIN", null);
    }

    @AfterEach
    void realClock() {
        AppTime.useSystemClock();
    }

    private JsonNode call(int status, MockHttpServletRequestBuilder request, String body) throws Exception {
        request.header("Authorization", token);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        var response = mockMvc.perform(request).andReturn().getResponse();
        assertEquals(status, response.getStatus(), response.getContentAsString());
        return json.readTree(response.getContentAsString());
    }

    private JsonNode generate(int status, String month, boolean confirm) throws Exception {
        return call(status, post(BILLS + "/generate"), "{\"billingMonth\":\"" + month + "\",\"confirmPastDue\":" + confirm + "}");
    }

    @Test
    void aVoidedMonthIsBilledAgain_forThatFlatOnly() throws Exception {
        asSystem(() -> jdbc.update("INSERT INTO flats (id, society_id, flat_number, block, floor, status) VALUES (?, ?, '102', 'A', 1, 'VACANT')",
                UUID.randomUUID(), t.id()));
        JsonNode first = generate(200, "2026-06-01", false);
        assertEquals(2, first.get("created").asInt());
        JsonNode wrong = first.get("bills").get(0);
        call(200, post(BILLS + "/" + wrong.get("id").asText() + "/void").param("reason", "wrong amount"), null);

        JsonNode again = generate(200, "2026-06-01", false);
        assertEquals(1, again.get("created").asInt());
        assertEquals(wrong.get("flatId").asText(), again.get("bills").get(0).get("flatId").asText());
        assertEquals(1, again.get("skippedExisting").asInt());
        assertEquals(1, again.get("skipped").size());

        // The new bill can be voided too, and the month billed a third time.
        call(200, post(BILLS + "/" + again.get("bills").get(0).get("id").asText() + "/void").param("reason", "again"), null);
        assertEquals(1, generate(200, "2026-06-01", false).get("created").asInt());
        assertEquals(0, generate(200, "2026-06-01", false).get("created").asInt());
    }

    @Test
    void aChangeFromJulyLeavesAprilToJuneAlone() throws Exception {
        String flat = "/api/v1/admin/flats/" + t.flat().getId() + "/billing";
        call(200, put(flat), "{\"customAmountPaise\":300000,\"effectiveFrom\":\"2026-04-01\"}");
        call(200, put(flat), "{\"customAmountPaise\":350000,\"effectiveFrom\":\"2026-07-01\"}");

        for (String month : List.of("2026-04-01", "2026-05-01", "2026-06-01")) {
            assertEquals(300_000, generate(200, month, true).get("bills").get(0).get("baseAmountPaise").asLong(), month);
        }
        assertEquals(350_000, generate(200, "2026-07-01", false).get("bills").get(0).get("baseAmountPaise").asLong());

        // Back to the society's amount from August: the history stays.
        call(204, delete(flat).param("from", "2026-08-01"), null);
        today("2026-07-05");
        assertEquals(250_000, generate(200, "2026-08-01", false).get("bills").get(0).get("baseAmountPaise").asLong());
        JsonNode schedule = call(200, get(flat + "/schedule"), null);
        assertEquals(3, schedule.size());
        assertTrue(schedule.get(2).get("customAmountPaise").isNull());
        assertTrue(schedule.get(2).get("upcoming").asBoolean());
        call(204, delete(flat + "/schedule/2026-08-01"), null);
        assertEquals(2, call(200, get(flat + "/schedule"), null).size());
    }

    @Test
    void onlyMonthsFromTwoBackToTheNextOneCanBeBilled() throws Exception {
        for (String month : List.of("2026-03-01", "2026-08-01")) {
            assertEquals("Choose a month from April 2026 to July 2026", generate(400, month, true).get("message").asText());
        }
        assertEquals(1, generate(200, "2026-07-01", false).get("created").asInt());
    }

    @Test
    void aPastDueMonthNeedsConfirming_andItsLateFeeWaits30Days() throws Exception {
        JsonNode refused = generate(400, "2026-05-01", false);
        assertEquals("BILLS_PAST_DUE", refused.get("code").asText());
        UUID bill = UUID.fromString(generate(200, "2026-05-01", true).get("bills").get(0).get("id").asText());
        UUID onTime = UUID.fromString(generate(200, "2026-06-01", false).get("bills").get(0).get("id").asText());
        assertNull(asSystem(() -> jdbc.queryForObject("SELECT late_fee_from FROM bills WHERE id = ?", LocalDate.class, onTime)));

        today("2026-07-04"); // day 29
        lateFees();
        assertEquals(0, fee(bill));
        assertEquals(5_000, fee(onTime));
        today("2026-07-05");
        lateFees();
        assertEquals(5_000, fee(bill));
    }

    private void lateFees() {
        asTenant(t.id(), () -> scheduler.processLateFeesForSociety(t.id()));
    }

    private long fee(UUID bill) {
        return asSystem(() -> jdbc.queryForObject("SELECT late_fee_paise FROM bills WHERE id = ?", Long.class, bill));
    }
}
