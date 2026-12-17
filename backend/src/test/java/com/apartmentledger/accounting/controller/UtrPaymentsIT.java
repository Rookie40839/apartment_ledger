package com.apartmentledger.accounting.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static com.apartmentledger.config.rls.TestScopes.asTenant;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.service.SesEmailService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** B2 end to end on real PostgreSQL: pay the society directly, submit the UTR, the committee confirms. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class UtrPaymentsIT extends PostgresRedisIT {

    private static final String ADMIN = "/api/v1/admin/accounting/payments";
    private static final String RESIDENT = "/api/v1/resident/accounting";
    private static final String DETAILS = "/api/v1/admin/settings/payment-details";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @MockBean private SesEmailService sesEmailService;

    private String admin(Tenant t, String role) {
        return jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of(role), "ADMIN", null);
    }

    private String resident(Tenant t) {
        return jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT", t.flat().getId());
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token, String body) throws Exception {
        request.header("Authorization", "Bearer " + token);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        return mockMvc.perform(request);
    }

    private Tenant configured() throws Exception {
        Tenant t = fixtures.tenant();
        call(put(DETAILS), admin(t, "ADMIN"), """
                {"upiVpa":"society@okaxis","payeeName":"Test Society","bankAccountNumber":"123456789012","ifsc":"hdfc0001234"}""")
                .andExpect(status().isOk()).andExpect(jsonPath("$.configured").value(true));
        return t;
    }

    private Bill bill(Tenant t, long paise) {
        return fixtures.bill(t, paise, AppTime.today().withDayOfMonth(1));
    }

    private static String utr() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }

    private ResultActions submit(String token, Bill bill, long paise, String utr) throws Exception {
        return call(post(RESIDENT + "/payments/submit"), token, """
                {"billId":"%s","amountPaise":%d,"paymentMethod":"UPI","utr":"%s","paymentDate":"%s"}"""
                .formatted(bill.getId(), paise, utr, AppTime.today()));
    }

    private String submitted(Tenant t, Bill bill, long paise, String utr) throws Exception {
        return json.readTree(submit(resident(t), bill, paise, utr).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andReturn().getResponse().getContentAsString()).get("id").asText();
    }

    private long ledgerRows(String paymentId, String account, String side) {
        return asSystem(() -> jdbc.queryForObject("""
                SELECT COALESCE(SUM(amount_paise), 0) FROM ledger_entries
                WHERE reference_id = ?::uuid AND account_type = ? AND entry_type = ?""", Long.class, paymentId, account, side));
    }

    @Test
    void submitConfirmPaysTheBillAndSendsTheReceipt() throws Exception {
        Tenant t = configured();
        Bill bill = bill(t, 300_000L);
        call(get(RESIDENT + "/payment-details?billId=" + bill.getId()), resident(t), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payablePaise").value(300_000))
                .andExpect(jsonPath("$.upiLink", startsWith("upi://pay?pa=society@okaxis&pn=Test%20Society&am=3000.00&cu=INR")));

        String utr = utr();
        String id = submitted(t, bill, 300_000L, utr);

        assertEquals("PENDING", fixtures.reload(bill).getStatus(), "nothing is applied before the committee confirms");
        assertEquals(0, ledgerRows(id, "BANK", "DEBIT"));
        call(get(RESIDENT + "/payments/" + id + "/receipt"), resident(t), null).andExpect(status().isBadRequest());
        call(get("/api/v1/dashboard/admin"), admin(t, "ADMIN"), null).andExpect(jsonPath("$.submittedPayments").value(1));
        call(get(ADMIN + "/submitted"), admin(t, "AUDITOR"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].residentName").value(t.resident().getFullName()))
                .andExpect(jsonPath("$[0].utr").value(utr));
        call(post(ADMIN + "/" + id + "/confirm"), admin(t, "AUDITOR"), null).andExpect(status().isForbidden());

        call(post(ADMIN + "/" + id + "/confirm"), admin(t, "ACCOUNTANT"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        Bill after = fixtures.reload(bill);
        assertEquals("PAID", after.getStatus());
        assertEquals(300_000L, after.getAmountPaidPaise());
        assertEquals(300_000L, ledgerRows(id, "BANK", "DEBIT"));
        assertEquals(300_000L, ledgerRows(id, "ACCOUNTS_RECEIVABLE", "CREDIT"));
        verify(sesEmailService, timeout(10_000)).sendEmailWithAttachment(
                eq(t.resident().getEmail()), eq("Payment Received"), anyString(), any());
        call(get(RESIDENT + "/payments/" + id + "/receipt"), resident(t), null).andExpect(status().isOk());
        call(post(ADMIN + "/" + id + "/confirm"), admin(t, "ADMIN"), null).andExpect(status().isConflict());
    }

    @Test
    void aUtrIsClaimedOnceUntilItIsRejected() throws Exception {
        Tenant t = configured();
        Bill bill = bill(t, 300_000L);
        String utr = utr();
        String id = submitted(t, bill, 100_000L, utr);

        submit(resident(t), bill, 50_000L, utr.substring(0, 4) + " " + utr.substring(4).toLowerCase())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("This UTR was already submitted"));
        call(post(ADMIN + "/offline"), admin(t, "ADMIN"), """
                {"billId":"%s","amountPaise":100000,"paymentMethod":"UPI","paymentDate":"%s","referenceId":"%s"}"""
                .formatted(bill.getId(), AppTime.today(), utr))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message", containsString("Confirm that submission")));

        call(post(ADMIN + "/" + id + "/reject"), admin(t, "ADMIN"), "{}").andExpect(status().isBadRequest());
        call(post(ADMIN + "/" + id + "/reject"), admin(t, "ADMIN"), "{\"note\":\"Not in the statement\"}")
                .andExpect(status().isOk());
        call(get(RESIDENT + "/payments"), resident(t), null)
                .andExpect(jsonPath("$[0].status").value("FAILED"))
                .andExpect(jsonPath("$[0].reviewNote").value("Not in the statement"));
        assertEquals(0L, fixtures.reload(bill).getAmountPaidPaise());

        submitted(t, bill, 100_000L, utr);
    }

    @Test
    void aUtrTheCommitteeAlreadyRecordedCannotBeSubmitted() throws Exception {
        Tenant t = configured();
        Bill bill = bill(t, 300_000L);
        String utr = utr();
        call(post(ADMIN + "/offline"), admin(t, "ADMIN"), """
                {"billId":"%s","amountPaise":100000,"paymentMethod":"UPI","paymentDate":"%s","referenceId":" %s "}"""
                .formatted(bill.getId(), AppTime.today(), utr.toLowerCase())).andExpect(status().isOk());
        submit(resident(t), bill, 100_000L, utr).andExpect(status().isConflict());
    }

    /** A4: a rejected payment is not a duplicate of its own correction. */
    @Test
    void reEnteringARejectedPaymentIsNotFlagged() throws Exception {
        Tenant t = configured();
        Bill bill = bill(t, 300_000L);
        String id = submitted(t, bill, 100_000L, utr());
        call(post(ADMIN + "/" + id + "/reject"), admin(t, "ADMIN"), "{\"note\":\"Wrong UTR\"}").andExpect(status().isOk());
        String offline = """
                {"billId":"%s","amountPaise":100000,"paymentMethod":"CASH","paymentDate":"%s"}"""
                .formatted(bill.getId(), AppTime.today());
        call(post(ADMIN + "/offline"), admin(t, "ADMIN"), offline).andExpect(jsonPath("$.status").value("CONFIRMED"));
        call(post(ADMIN + "/offline"), admin(t, "ADMIN"), offline).andExpect(jsonPath("$.status").value("FLAGGED"));
    }

    @Test
    void aResidentCannotSubmitForAnotherFlatOrSociety() throws Exception {
        Tenant a = configured();
        Tenant b = configured();
        Bill theirs = bill(b, 300_000L);
        submit(resident(a), theirs, 100_000L, utr()).andExpect(status().isNotFound());

        String neighbour = jwtService.generateAccessToken(
                UUID.randomUUID(), b.id(), List.of("RESIDENT"), "RESIDENT", UUID.randomUUID());
        submit(neighbour, theirs, 100_000L, utr()).andExpect(status().isForbidden());
        call(get(RESIDENT + "/payment-details?billId=" + theirs.getId()), neighbour, null).andExpect(status().isForbidden());
    }

    @Test
    void onlyAdminsChangePaymentDetails() throws Exception {
        Tenant t = configured();
        for (String role : List.of("ACCOUNTANT", "AUDITOR")) {
            call(put(DETAILS), admin(t, role), "{}").andExpect(status().isForbidden());
            call(get(DETAILS), admin(t, role), null).andExpect(jsonPath("$.ifsc").value("HDFC0001234"));
        }
        call(put(DETAILS), resident(t), "{}").andExpect(status().isForbidden());
    }

    @Test
    void anotherSocietySeesNeitherDetailsNorSubmissions() throws Exception {
        Tenant a = configured();
        Tenant b = fixtures.tenantWithoutPaymentDetails();
        String id = submitted(a, bill(a, 300_000L), 100_000L, utr());

        // Through the application's restricted role, so this is the database policy, not the service.
        assertEquals(1, asTenant(a.id(), () -> jdbc.queryForObject("SELECT count(*) FROM society_payment_details", Integer.class)));
        assertEquals(0, asTenant(b.id(), () -> jdbc.queryForObject("SELECT count(*) FROM society_payment_details", Integer.class)));
        assertEquals(0, asTenant(b.id(), () -> jdbc.queryForObject(
                "SELECT count(*) FROM payments WHERE id = ?::uuid", Integer.class, id)));
        assertEquals(0, asTenant(b.id(), () -> jdbc.update("UPDATE society_payment_details SET upi_vpa = 'thief@okaxis'")));
        assertThrows(DataAccessException.class, () -> asTenant(b.id(), () -> jdbc.update(
                "INSERT INTO society_payment_details (society_id, updated_by) VALUES (?, ?)", UUID.randomUUID(), UUID.randomUUID())));

        call(get(DETAILS), admin(b, "ADMIN"), null).andExpect(jsonPath("$.configured").value(false));
        call(get(ADMIN + "/submitted"), admin(b, "ADMIN"), null).andExpect(jsonPath("$.length()").value(0));
        call(post(ADMIN + "/" + id + "/confirm"), admin(b, "ADMIN"), null).andExpect(status().isNotFound());
    }

    private List<Integer> atOnce(int copies, java.util.concurrent.Callable<Integer> work) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(copies);
        try {
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < copies; i++) {
                futures.add(pool.submit(() -> {
                    go.await();
                    return work.call();
                }));
            }
            go.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : futures) statuses.add(f.get());
            return statuses.stream().sorted().toList();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentConfirmsApplyOnce() throws Exception {
        Tenant t = configured();
        Bill bill = bill(t, 300_000L);
        String id = submitted(t, bill, 100_000L, utr());
        String token = admin(t, "ADMIN");

        List<Integer> statuses = atOnce(4, () -> call(post(ADMIN + "/" + id + "/confirm"), token, null)
                .andReturn().getResponse().getStatus());

        assertEquals(List.of(200, 409, 409, 409), statuses);
        assertEquals(100_000L, fixtures.reload(bill).getAmountPaidPaise());
        assertEquals(100_000L, ledgerRows(id, "BANK", "DEBIT"));
    }

    @Test
    void concurrentSubmissionsOfOneUtrAreClaimedOnce() throws Exception {
        Tenant t = configured();
        // Two bills, so the bill lock does not serialise them and the unique index has to.
        Bill one = bill(t, 300_000L);
        Bill two = fixtures.bill(t, 300_000L, AppTime.today().withDayOfMonth(1).minusMonths(1));
        String token = resident(t);
        String utr = utr();
        java.util.concurrent.atomic.AtomicInteger n = new java.util.concurrent.atomic.AtomicInteger();

        List<Integer> statuses = atOnce(4, () -> submit(token, n.getAndIncrement() % 2 == 0 ? one : two, 100_000L, utr)
                .andReturn().getResponse().getStatus());

        assertEquals(List.of(200, 409, 409, 409), statuses);
    }
}
