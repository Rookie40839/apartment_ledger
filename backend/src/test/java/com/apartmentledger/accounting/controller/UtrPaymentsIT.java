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
    @Autowired private com.apartmentledger.accounting.service.AccountingScheduler scheduler;
    @Autowired private com.apartmentledger.accounting.repository.BillRepository billRepository;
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

    private String allocations(Bill[] bills, long paise) {
        return java.util.Arrays.stream(bills).map(b -> "{\"billId\":\"" + b.getId() + "\",\"amountPaise\":" + paise + "}")
                .collect(java.util.stream.Collectors.joining(","));
    }

    private ResultActions submitSplit(String token, String utr, long paiseEach, Bill... bills) throws Exception {
        return call(post(RESIDENT + "/payments/submit"), token, """
                {"paymentMethod":"NEFT","utr":"%s","paymentDate":"%s","allocations":[%s]}"""
                .formatted(utr, AppTime.today(), allocations(bills, paiseEach)));
    }

    private com.fasterxml.jackson.databind.JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    /** The payments row of a submission for one bill. */
    private String part(String submissionId, Bill bill) {
        return asSystem(() -> jdbc.queryForObject("SELECT id FROM payments WHERE submission_id = ?::uuid AND bill_id = ?",
                String.class, submissionId, bill.getId()));
    }

    private Bill[] monthlyBills(Tenant t, int count) {
        Bill[] bills = new Bill[count];
        for (int i = 0; i < count; i++) {
            bills[i] = fixtures.bill(t, 300_000L, AppTime.today().withDayOfMonth(1).minusMonths(i));
        }
        return bills;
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
        String payment = part(id, bill);

        assertEquals("PENDING", fixtures.reload(bill).getStatus(), "nothing is applied before the committee confirms");
        assertEquals(0, ledgerRows(payment, "BANK", "DEBIT"));
        call(get(RESIDENT + "/payments/" + payment + "/receipt"), resident(t), null).andExpect(status().isBadRequest());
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
        assertEquals(300_000L, ledgerRows(payment, "BANK", "DEBIT"));
        assertEquals(300_000L, ledgerRows(payment, "ACCOUNTS_RECEIVABLE", "CREDIT"));
        verify(sesEmailService, timeout(10_000)).sendEmailWithAttachment(
                eq(t.resident().getEmail()), eq("Payment Received"), anyString(), any());
        call(get(RESIDENT + "/payments/" + payment + "/receipt"), resident(t), null).andExpect(status().isOk());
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

    private org.springframework.test.web.servlet.ResultActions offline(Tenant t, Bill bill, long paise, String method, String ref)
            throws Exception {
        return call(post(ADMIN + "/offline"), admin(t, "ADMIN"), """
                {"billId":"%s","amountPaise":%d,"paymentMethod":"%s","paymentDate":"%s","referenceId":%s}"""
                .formatted(bill.getId(), paise, method, AppTime.today(), ref == null ? "null" : "\"" + ref + "\""));
    }

    /** W7: the committee cannot count one transfer twice, whoever typed it first. */
    @Test
    void theCommitteeCannotRecordOneUtrTwice() throws Exception {
        Tenant t = configured();
        Bill bill = bill(t, 300_000L);
        Bill other = fixtures.bill(t, 300_000L, bill.getBillingMonth().minusMonths(1));
        String utr = utr();
        offline(t, bill, 100_000L, "UPI", utr).andExpect(status().isOk());
        offline(t, other, 90_000L, "NEFT", " " + utr.toLowerCase() + " ").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This UTR is already on another recorded payment. Do not record it again."));
        assertEquals(0L, fixtures.reload(other).getAmountPaidPaise());

        // Cash has no UTR, and a short note is not one.
        offline(t, other, 10_000L, "CASH", null).andExpect(status().isOk());
        offline(t, other, 11_000L, "CASH", "BOOK123").andExpect(status().isOk());
        offline(t, other, 12_000L, "CASH", "BOOK123").andExpect(status().isOk());
        offline(t, other, 13_000L, "UPI", "gpay").andExpect(status().isOk());
        offline(t, other, 14_000L, "UPI", "gpay").andExpect(status().isOk());

        // Another society may have the same reference.
        Tenant b = configured();
        offline(b, bill(b, 300_000L), 100_000L, "UPI", utr).andExpect(status().isOk());
    }

    @Test
    void oneUtrRecordedByTwoPeopleAtOnceCountsOnce() throws Exception {
        Tenant t = configured();
        Bill a = bill(t, 300_000L);
        Bill b = fixtures.bill(t, 300_000L, a.getBillingMonth().minusMonths(1));
        for (int round = 0; round < 5; round++) {
            String utr = utr();
            long amount = 1_000L + round;
            java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
            try {
                List<java.util.concurrent.Future<Integer>> calls = new java.util.ArrayList<>();
                for (Bill bill : List.of(a, b)) {
                    calls.add(pool.submit(() -> {
                        go.await();
                        return offline(t, bill, amount, "UPI", utr).andReturn().getResponse().getStatus();
                    }));
                }
                go.countDown();
                List<Integer> statuses = new java.util.ArrayList<>();
                for (var f : calls) statuses.add(f.get(60, java.util.concurrent.TimeUnit.SECONDS));
                assertEquals(List.of(200, 409), statuses.stream().sorted().toList());
            } finally {
                pool.shutdownNow();
            }
        }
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
                "SELECT count(*) FROM payments WHERE submission_id = ?::uuid", Integer.class, id)));
        assertEquals(0, asTenant(b.id(), () -> jdbc.update("UPDATE society_payment_details SET upi_vpa = 'thief@okaxis'")));
        assertThrows(DataAccessException.class, () -> asTenant(b.id(), () -> jdbc.update(
                "INSERT INTO society_payment_details (society_id, updated_by) VALUES (?, ?)", UUID.randomUUID(), UUID.randomUUID())));

        assertEquals(1, asTenant(a.id(), () -> jdbc.queryForObject("SELECT count(*) FROM payment_submissions", Integer.class)));
        assertEquals(0, asTenant(b.id(), () -> jdbc.queryForObject("SELECT count(*) FROM payment_submissions", Integer.class)));
        assertEquals(0, asTenant(b.id(), () -> jdbc.update("UPDATE payment_submissions SET status = 'CONFIRMED'")));
        assertThrows(DataAccessException.class, () -> asTenant(b.id(), () -> jdbc.update("""
                INSERT INTO payment_submissions (society_id, flat_id, utr, utr_normalized, payment_method, payment_date,
                    total_paise, submitted_by) VALUES (?, ?, 'X12345', 'X12345', 'UPI', current_date, 1, ?)""",
                a.id(), a.flat().getId(), a.resident().getId())));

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

    // ---- V2: one transfer, several bills ----

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {2, 3})
    void oneTransferPaysSeveralBills(int count) throws Exception {
        Tenant t = configured();
        Bill[] bills = monthlyBills(t, count);
        String utr = utr();
        String id = body(submitSplit(resident(t), utr, 300_000L, bills).andExpect(status().isOk())
                .andExpect(jsonPath("$.amountPaise").value(300_000L * count))).get("id").asText();
        submitSplit(resident(t), utr, 1L, fixtures.bill(t, 100L, AppTime.today().withDayOfMonth(1).minusMonths(6)))
                .andExpect(status().isConflict());

        call(get(ADMIN + "/submitted"), admin(t, "AUDITOR"), null)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].allocations.length()").value(count))
                .andExpect(jsonPath("$[0].allocations[0].billId").value(bills[count - 1].getId().toString()))
                .andExpect(jsonPath("$[0].allocations[0].aptCode").value(t.resident().getAptCode()))
                .andExpect(jsonPath("$[0].allocations[0].amountPaise").value(300_000));
        call(get("/api/v1/dashboard/admin"), admin(t, "ADMIN"), null).andExpect(jsonPath("$.submittedPayments").value(1));

        call(post(ADMIN + "/" + id + "/confirm"), admin(t, "ADMIN"), null).andExpect(status().isOk());
        for (Bill bill : bills) {
            assertEquals("PAID", fixtures.reload(bill).getStatus());
            String payment = part(id, bill);
            assertEquals(2, (int) asSystem(() -> jdbc.queryForObject(
                    "SELECT count(*) FROM ledger_entries WHERE reference_id = ?::uuid", Integer.class, payment)));
            assertEquals(300_000L, ledgerRows(payment, "BANK", "DEBIT"));
            assertEquals(300_000L, ledgerRows(payment, "ACCOUNTS_RECEIVABLE", "CREDIT"));
            call(get(RESIDENT + "/payments/" + payment + "/receipt"), resident(t), null).andExpect(status().isOk());
        }
        call(post(ADMIN + "/offline"), admin(t, "ADMIN"), """
                {"billId":"%s","amountPaise":100,"paymentMethod":"UPI","paymentDate":"%s","referenceId":"%s"}"""
                .formatted(fixtures.bill(t, 100L, AppTime.today().withDayOfMonth(1).minusMonths(8)).getId(), AppTime.today(), utr))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message", containsString("already confirmed")));
    }

    @Test
    void aSplitIsRefusedWholeForAnotherFlatsBillOrTooMuch() throws Exception {
        Tenant t = configured();
        Bill[] mine = monthlyBills(t, 2);
        Bill theirs = bill(configured(), 300_000L);
        submitSplit(resident(t), utr(), 100L, mine[0], theirs).andExpect(status().isNotFound());
        submitSplit(resident(t), utr(), 300_001L, mine).andExpect(status().isBadRequest());
        submitSplit(resident(t), utr(), 100L, mine[0], mine[0]).andExpect(status().isBadRequest());
        // What already waits counts against the next one.
        submitSplit(resident(t), utr(), 200_000L, mine).andExpect(status().isOk());
        submitSplit(resident(t), utr(), 100_001L, mine).andExpect(status().isBadRequest());
        assertEquals(2, (int) asSystem(() -> jdbc.queryForObject(
                "SELECT count(*) FROM payments WHERE society_id = ?", Integer.class, t.id())));
    }

    @Test
    void confirmChangesNothingIfOneBillWasPaidMeanwhile() throws Exception {
        Tenant t = configured();
        Bill[] bills = monthlyBills(t, 2);
        String id = body(submitSplit(resident(t), utr(), 300_000L, bills).andExpect(status().isOk())).get("id").asText();
        call(post(ADMIN + "/offline"), admin(t, "ADMIN"), """
                {"billId":"%s","amountPaise":1000,"paymentMethod":"CASH","paymentDate":"%s"}"""
                .formatted(bills[1].getId(), AppTime.today())).andExpect(status().isOk());

        String month = java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.ENGLISH)
                .format(bills[1].getBillingMonth());
        call(post(ADMIN + "/" + id + "/confirm"), admin(t, "ADMIN"), null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString(month)));
        assertEquals(0L, fixtures.reload(bills[0]).getAmountPaidPaise());
        assertEquals(1_000L, fixtures.reload(bills[1]).getAmountPaidPaise());
        assertEquals(2, (int) asSystem(() -> jdbc.queryForObject(
                "SELECT count(*) FROM payments WHERE submission_id = ?::uuid AND status = 'SUBMITTED'", Integer.class, id)));

        // Rejecting by the id of one of its payments, as an older app would, rejects the whole transfer.
        call(post(ADMIN + "/" + part(id, bills[0]) + "/reject"), admin(t, "ADMIN"), "{\"note\":\"Paid twice\"}")
                .andExpect(status().isOk());
        assertEquals(2, (int) asSystem(() -> jdbc.queryForObject(
                "SELECT count(*) FROM payments WHERE submission_id = ?::uuid AND status = 'FAILED'", Integer.class, id)));
    }

    /** Two transfers over the same two bills, listed in opposite orders, confirmed at once: no deadlock, each applied once. */
    @Test
    void concurrentConfirmsOfOverlappingSplits() throws Exception {
        Tenant t = configured();
        Bill[] bills = monthlyBills(t, 2);
        String token = admin(t, "ADMIN");
        List<String> ids = new ArrayList<>();
        for (Bill[] order : List.of(bills, new Bill[] {bills[1], bills[0]})) {
            ids.add(body(submitSplit(resident(t), utr(), 100_000L, order).andExpect(status().isOk())).get("id").asText());
        }
        java.util.concurrent.atomic.AtomicInteger n = new java.util.concurrent.atomic.AtomicInteger();
        List<Integer> statuses = atOnce(4, () -> call(post(ADMIN + "/" + ids.get(n.getAndIncrement() % 2) + "/confirm"), token, null)
                .andReturn().getResponse().getStatus());
        assertEquals(List.of(200, 200, 409, 409), statuses);
        for (Bill bill : bills) assertEquals(200_000L, fixtures.reload(bill).getAmountPaidPaise());
    }

    /** V4 on the real database: the fee waits with the payment, and a late payment still carries it. */
    @Test
    void theLateFeeWaitsWithThePayment() throws Exception {
        Tenant t = configured();
        asSystem(() -> jdbc.update("INSERT INTO billing_config (society_id, late_fee_type, late_fee_value_paise) VALUES (?, 'FLAT', 5000)"
                + " ON CONFLICT (society_id) DO UPDATE SET late_fee_type = 'FLAT', late_fee_value_paise = 5000", t.id()));
        Bill[] bills = monthlyBills(t, 4);
        Bill rejected = bills[2];
        Bill late = bills[3];
        String first = submitted(t, rejected, 300_000L, utr());
        String fake = submitted(t, late, 1_000L, utr());
        Runnable night = () -> asTenant(t.id(), () -> {
            scheduler.processLateFeesForSociety(t.id());
            return null;
        });
        night.run();
        for (Bill b : List.of(rejected, late)) {
            assertEquals("OVERDUE", fixtures.reload(b).getStatus());
            assertEquals(0L, fixtures.reload(b).getLateFeePaise());
        }

        call(post(ADMIN + "/" + first + "/reject"), admin(t, "ADMIN"), "{\"note\":\"Not received\"}").andExpect(status().isOk());
        night.run();
        night.run();
        assertEquals(5_000L, fixtures.reload(rejected).getLateFeePaise());
        assertEquals(0L, fixtures.reload(late).getLateFeePaise());

        // Paid today, long after the due date, while the made-up payment held the fee back.
        call(post(ADMIN + "/" + fake + "/reject"), admin(t, "ADMIN"), "{\"note\":\"Not received\"}").andExpect(status().isOk());
        String real = submitted(t, late, 300_000L, utr());
        call(post(ADMIN + "/" + real + "/confirm"), admin(t, "ADMIN"), null).andExpect(status().isOk());
        Bill after = fixtures.reload(late);
        assertEquals("PARTIALLY_PAID", after.getStatus());
        assertEquals(305_000L, after.getTotalPaise());
        assertEquals(300_000L, after.getAmountPaidPaise());
    }

    /** W2: the late fee job and a confirm on one bill at once. Neither may overwrite the other. */
    @Test
    void theNightlyRunAndAConfirmAtOnceLoseNothing() throws Exception {
        Tenant t = configured();
        asSystem(() -> jdbc.update("INSERT INTO billing_config (society_id, late_fee_type, late_fee_value_paise) VALUES (?, 'FLAT', 5000)"
                + " ON CONFLICT (society_id) DO UPDATE SET late_fee_type = 'FLAT', late_fee_value_paise = 5000", t.id()));
        String token = admin(t, "ADMIN");
        for (int round = 2; round < 12; round++) {
            Bill bill = fixtures.bill(t, 300_000L, AppTime.today().withDayOfMonth(1).minusMonths(round));
            String id = submitted(t, bill, 100_000L, utr());
            java.util.concurrent.atomic.AtomicInteger n = new java.util.concurrent.atomic.AtomicInteger();
            assertEquals(List.of(200, 200), atOnce(2, () -> {
                if (n.getAndIncrement() == 0) {
                    return call(post(ADMIN + "/" + id + "/confirm"), token, null).andReturn().getResponse().getStatus();
                }
                asTenant(t.id(), () -> {
                    scheduler.processLateFeesForSociety(t.id());
                    return null;
                });
                return 200;
            }));
            Bill after = fixtures.reload(bill);
            assertEquals(100_000L, after.getAmountPaidPaise());
            assertEquals(300_000L + after.getLateFeePaise(), after.getTotalPaise());
            assertEquals(100_000L, ledgerRows(part(id, bill), "ACCOUNTS_RECEIVABLE", "CREDIT"));
        }
    }

    @Test
    void aWaitingBillCannotBeVoidedOrWaived_untilThePaymentIsDecided() throws Exception {
        Tenant t = configured();
        Bill bill = bill(t, 300_000L);
        asSystem(() -> jdbc.update("UPDATE bills SET late_fee_paise = 1000, total_paise = 301000 WHERE id = ?", bill.getId()));
        String id = submitted(t, bill, 100_000L, utr());
        String url = "/api/v1/admin/accounting/bills/" + bill.getId();
        for (String change : List.of("/void", "/waive-late-fee")) {
            call(post(url + change).param("reason", "Wrong"), admin(t, "ADMIN"), null).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message", containsString("waiting for confirmation")));
        }
        call(post(ADMIN + "/" + id + "/reject"), admin(t, "ADMIN"), "{\"note\":\"Not received\"}").andExpect(status().isOk());
        call(post(url + "/void").param("reason", "Wrong"), admin(t, "ADMIN"), null).andExpect(status().isOk());
    }

    /** The backstop: a write from a copy read before someone else's change is refused. */
    @Test
    void aStaleCopyOfABillCannotBeSaved() throws Exception {
        Tenant t = configured();
        Bill bill = bill(t, 300_000L);
        Bill one = fixtures.reload(bill);
        Bill two = fixtures.reload(bill);
        one.setDescription("first");
        asSystem(() -> billRepository.saveAndFlush(one));
        two.setDescription("second");
        var e = org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.OptimisticLockingFailureException.class,
                () -> asSystem(() -> billRepository.saveAndFlush(two)));
        var response = new com.apartmentledger.common.exception.GlobalExceptionHandler().handleStaleWrite(e);
        assertEquals(409, response.getStatusCode().value());
        assertEquals("first", fixtures.reload(bill).getDescription());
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
        assertEquals(100_000L, ledgerRows(part(id, bill), "BANK", "DEBIT"));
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
