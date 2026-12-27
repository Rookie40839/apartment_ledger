package com.apartmentledger.accounting.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static com.apartmentledger.config.rls.TestScopes.asTenant;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.service.AccountingScheduler;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.email.EmailSender;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** L1 on the real database: a fee charged tonight goes when the money left the resident's bank before it. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class LateFeePaymentDateIT extends PostgresRedisIT {

    private static final String PAYMENTS = "/api/v1/admin/accounting/payments";
    private static final String CHANGED = "This payment changed since you opened it";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AccountingScheduler scheduler;
    @Autowired private ObjectMapper json;
    @MockBean private EmailSender emailSender;

    private final LocalDate today = AppTime.today();

    private ResultActions call(MockHttpServletRequestBuilder request, Tenant t, String role, String body) throws Exception {
        boolean resident = "RESIDENT".equals(role);
        request.header("Authorization", "Bearer " + jwtService.generateAccessToken(
                resident ? t.resident().getId() : t.admin().getId(), t.id(), List.of(role),
                resident ? "RESIDENT" : "ADMIN", resident ? t.flat().getId() : null));
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        return mockMvc.perform(request);
    }

    /** A bill of Rs. 3,000 due last month, with Rs. 50 of late fee charged tonight. */
    private Bill billWithFee(Tenant t, int monthsAgo) {
        asSystem(() -> jdbc.update("INSERT INTO billing_config (society_id, late_fee_type, late_fee_value_paise) VALUES (?, 'FLAT', 5000)"
                + " ON CONFLICT (society_id) DO UPDATE SET late_fee_type = 'FLAT', late_fee_value_paise = 5000", t.id()));
        Bill bill = fixtures.bill(t, 300_000L, today.withDayOfMonth(1).minusMonths(monthsAgo));
        assertEquals(0, asTenant(t.id(), () -> scheduler.processLateFeesForSociety(t.id())));
        assertEquals(305_000L, fixtures.reload(bill).getTotalPaise());
        return bill;
    }

    private String submit(Tenant t, Bill bill, long paise, LocalDate paidOn) throws Exception {
        return json.readTree(call(post("/api/v1/resident/accounting/payments/submit"), t, "RESIDENT", """
                {"billId":"%s","amountPaise":%d,"paymentMethod":"UPI","utr":"%s","paymentDate":"%s"}""".formatted(
                bill.getId(), paise, UUID.randomUUID().toString().replace("-", "").substring(0, 12), paidOn))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").asText();
    }

    private void assertFeeGone(Tenant t, Bill bill) {
        Bill after = fixtures.reload(bill);
        assertEquals("PAID", after.getStatus());
        assertEquals(300_000L, after.getTotalPaise());
        assertEquals(0L, after.getLateFeePaise());
        assertEquals("5000|Paid on " + java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH)
                        .format(bill.getDueDate()) + ", before this fee was charged|" + t.admin().getId(),
                asSystem(() -> jdbc.queryForObject("SELECT waived_amount_paise || '|' || reason || '|' || waived_by"
                        + " FROM late_fee_waivers WHERE bill_id = ?", String.class, bill.getId())));
        assertEquals(0L, asSystem(() -> jdbc.queryForObject("SELECT sum(CASE entry_type WHEN 'DEBIT' THEN amount_paise ELSE -amount_paise END)"
                + " FROM ledger_entries WHERE society_id = ?", Long.class, t.id())));
        assertEquals(0L, asSystem(() -> jdbc.queryForObject("SELECT sum(CASE entry_type WHEN 'DEBIT' THEN amount_paise ELSE -amount_paise END)"
                + " FROM ledger_entries WHERE society_id = ? AND account_type = 'LATE_FEE'", Long.class, t.id())));
    }

    @Test
    void confirmRemovesTheFee_onlyWhenTheConfirmerSawIt() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = billWithFee(t, 2);
        String id = submit(t, bill, 300_000L, bill.getDueDate());
        call(get(PAYMENTS + "/" + id + "/confirm-preview"), t, "AUDITOR", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentDate").value(bill.getDueDate().toString()))
                .andExpect(jsonPath("$.lateFeeRemovedPaise").value(5_000))
                .andExpect(jsonPath("$.parts.length()").value(1))
                .andExpect(jsonPath("$.parts[0].billId").value(bill.getId().toString()))
                .andExpect(jsonPath("$.parts[0].billingMonth").value(bill.getBillingMonth().toString()))
                .andExpect(jsonPath("$.parts[0].amountPaise").value(300_000))
                .andExpect(jsonPath("$.parts[0].outstandingPaise").value(305_000))
                .andExpect(jsonPath("$.parts[0].lateFeeRemovedPaise").value(5_000));
        assertEquals(305_000L, fixtures.reload(bill).getTotalPaise(), "a preview changes nothing");

        for (String body : new String[] {null, "{}", "{\"expectedLateFeeRemovedPaise\":4999}"}) {
            call(post(PAYMENTS + "/" + id + "/confirm"), t, "ADMIN", body).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message", containsString(CHANGED)));
        }
        assertEquals(0L, fixtures.reload(bill).getAmountPaidPaise());
        call(post(PAYMENTS + "/" + id + "/confirm"), t, "ADMIN", "{\"expectedLateFeeRemovedPaise\":5000}").andExpect(status().isOk());
        assertFeeGone(t, bill);
        call(get(PAYMENTS + "/" + id + "/confirm-preview"), t, "ADMIN", null).andExpect(status().isConflict());
    }

    @Test
    void aPaymentMadeAfterTheFeeConfirmsAsBefore() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = billWithFee(t, 2);
        String id = submit(t, bill, 300_000L, today);
        call(get(PAYMENTS + "/" + id + "/confirm-preview"), t, "ADMIN", null).andExpect(jsonPath("$.lateFeeRemovedPaise").value(0));
        call(post(PAYMENTS + "/" + id + "/confirm"), t, "ADMIN", null).andExpect(status().isOk());
        Bill after = fixtures.reload(bill);
        assertEquals("PARTIALLY_PAID", after.getStatus());
        assertEquals(5_000L, after.outstandingPaise());
    }

    /** Held back while the UTR waited, and owed because the resident paid that night or later. */
    @Test
    void thePreviewShowsAHeldBackFeeThatConfirmAdds() throws Exception {
        Tenant t = fixtures.tenant();
        asSystem(() -> jdbc.update("INSERT INTO billing_config (society_id, late_fee_type, late_fee_value_paise) VALUES (?, 'FLAT', 5000)"
                + " ON CONFLICT (society_id) DO UPDATE SET late_fee_type = 'FLAT', late_fee_value_paise = 5000", t.id()));
        Bill bill = fixtures.bill(t, 300_000L, today.withDayOfMonth(1).minusMonths(2));
        String id = submit(t, bill, 300_000L, today);
        call(get(PAYMENTS + "/" + id + "/confirm-preview"), t, "ADMIN", null).andExpect(jsonPath("$.lateFeeAddedPaise").value(0));
        asTenant(t.id(), () -> scheduler.processLateFeesForSociety(t.id()));

        call(get(PAYMENTS + "/" + id + "/confirm-preview"), t, "ADMIN", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.lateFeeAddedPaise").value(5_000))
                .andExpect(jsonPath("$.parts[0].lateFeeAddedPaise").value(5_000));
        assertEquals(0L, fixtures.reload(bill).getLateFeePaise(), "a preview changes nothing");
        call(post(PAYMENTS + "/" + id + "/confirm"), t, "ADMIN", "{\"expectedLateFeeRemovedPaise\":0,\"expectedLateFeeAddedPaise\":0}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message", containsString(CHANGED)));

        call(post(PAYMENTS + "/" + id + "/confirm"), t, "ADMIN", "{\"expectedLateFeeRemovedPaise\":0,\"expectedLateFeeAddedPaise\":5000}")
                .andExpect(status().isOk());
        Bill after = fixtures.reload(bill);
        assertEquals("PARTIALLY_PAID", after.getStatus());
        assertEquals(5_000L, after.outstandingPaise());
    }

    @Test
    void anOfflinePaymentDatedBeforeTheFeeRemovesItToo() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = billWithFee(t, 2);
        call(get(PAYMENTS + "/offline/preview").param("billId", bill.getId().toString()).param("amountPaise", "300000")
                .param("paymentDate", bill.getDueDate().toString()), t, "ACCOUNTANT", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.lateFeeRemovedPaise").value(5_000));
        String body = """
                {"billId":"%s","amountPaise":300000,"paymentMethod":"CASH","paymentDate":"%s"%s}""";
        call(post(PAYMENTS + "/offline"), t, "ADMIN", body.formatted(bill.getId(), bill.getDueDate(), "")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString(CHANGED)));
        call(post(PAYMENTS + "/offline"), t, "ADMIN", body.formatted(bill.getId(), bill.getDueDate(), ",\"expectedLateFeeRemovedPaise\":5000"))
                .andExpect(status().isOk());
        assertFeeGone(t, bill);
        call(get(PAYMENTS + "/offline/preview").param("billId", bill.getId().toString()).param("amountPaise", "1")
                .param("paymentDate", today.toString()), fixtures.tenant(), "ADMIN", null).andExpect(status().isNotFound());
    }

    /** A payment recorded by hand and held back as a possible duplicate follows the same rule when it is confirmed. */
    @Test
    void aFlaggedPaymentFollowsTheSameRule() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = billWithFee(t, 2);
        String id = asSystem(() -> jdbc.queryForObject("""
                INSERT INTO payments (society_id, bill_id, flat_id, apt_code, amount_paise, payment_method, payment_date, status, recorded_by)
                VALUES (?, ?, ?, ?, 300000, 'CASH', ?, 'FLAGGED', ?) RETURNING id""", String.class, t.id(), bill.getId(),
                t.flat().getId(), t.resident().getAptCode(), bill.getDueDate(), t.admin().getId()));
        call(get(PAYMENTS + "/" + id + "/confirm-preview"), t, "ADMIN", null).andExpect(jsonPath("$.lateFeeRemovedPaise").value(5_000));
        call(post(PAYMENTS + "/" + id + "/confirm"), t, "ADMIN", null).andExpect(status().isConflict());
        call(post(PAYMENTS + "/" + id + "/confirm"), t, "ADMIN", "{\"expectedLateFeeRemovedPaise\":5000}").andExpect(status().isOk());
        assertFeeGone(t, bill);
    }
}
