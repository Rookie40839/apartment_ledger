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
import com.apartmentledger.operations.email.EmailSender;
import com.apartmentledger.support.Mail;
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
    @Autowired private com.apartmentledger.accounting.repository.LedgerEntryRepository ledgerEntryRepository;
    @Autowired private ObjectMapper json;
    @MockBean private EmailSender emailSender;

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
        verify(emailSender, timeout(10_000)).send(Mail.attached(t.resident().getEmail(), "Payment Received"));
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
        offline(t, other, 11_000L, "CASH", " ").andExpect(status().isOk()).andExpect(jsonPath("$.referenceId").isEmpty());
        offline(t, other, 12_000L, "CASH", "BOOK123").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "A cash payment has no transaction ID. Leave it empty; a receipt number can go in the notes."));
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

    /**
     * L2: a bill that received another payment while the UTR waited takes what it still owes; the rest becomes
     * credit, but only once the confirmer has seen the amount (409 before). The ledger stays balanced.
     */
    @Test
    void aBillPaidMeanwhileTakesWhatItOwesAndTheRestBecomesCredit() throws Exception {
        Tenant t = configured();
        Bill[] bills = monthlyBills(t, 2);
        String id = body(submitSplit(resident(t), utr(), 300_000L, bills).andExpect(status().isOk())).get("id").asText();
        call(post(ADMIN + "/offline"), admin(t, "ADMIN"), """
                {"billId":"%s","amountPaise":1000,"paymentMethod":"CASH","paymentDate":"%s"}"""
                .formatted(bills[1].getId(), AppTime.today())).andExpect(status().isOk());

        call(get(ADMIN + "/" + id + "/confirm-preview"), admin(t, "ADMIN"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.creditPaise").value(1000))
                .andExpect(jsonPath("$.parts[*].toCreditPaise", org.hamcrest.Matchers.containsInAnyOrder(0, 1000)))
                .andExpect(jsonPath("$.parts[*].appliedPaise", org.hamcrest.Matchers.containsInAnyOrder(300_000, 299_000)));
        call(post(ADMIN + "/" + id + "/confirm"), admin(t, "ADMIN"), null).andExpect(status().isConflict());
        call(post(ADMIN + "/" + id + "/confirm"), admin(t, "ADMIN"), "{\"expectedCreditPaise\":999}")
                .andExpect(status().isConflict());
        assertEquals(0L, fixtures.reload(bills[0]).getAmountPaidPaise(), "nothing confirmed yet");

        call(post(ADMIN + "/" + id + "/confirm"), admin(t, "ADMIN"), "{\"expectedCreditPaise\":1000}")
                .andExpect(status().isOk());
        assertEquals(300_000L, fixtures.reload(bills[0]).getAmountPaidPaise());
        assertEquals(300_000L, fixtures.reload(bills[1]).getAmountPaidPaise());
        assertEquals("PAID", fixtures.reload(bills[1]).getStatus());
        assertEquals(299_000L, asSystem(() -> jdbc.queryForObject(
                "SELECT amount_paise FROM payments WHERE submission_id = ?::uuid AND bill_id = ?", Long.class, id, bills[1].getId())));
        assertEquals(1_000L, asSystem(() -> jdbc.queryForObject("SELECT COALESCE(SUM(amount_paise), 0) FROM ledger_entries"
                + " WHERE society_id = ? AND account_type = 'RESIDENT_ADVANCE' AND entry_type = 'CREDIT'"
                + " AND reference_type = 'PAYMENT_SUBMISSION'", Long.class, t.id())));
        assertEquals(601_000L, asSystem(() -> jdbc.queryForObject("SELECT SUM(amount_paise) FROM ledger_entries"
                + " WHERE society_id = ? AND account_type = 'BANK' AND entry_type = 'DEBIT'", Long.class, t.id())),
                "every rupee that reached the bank is on the ledger once");
        assertEquals(0L, asSystem(() -> jdbc.queryForObject("SELECT SUM(CASE entry_type WHEN 'DEBIT' THEN amount_paise"
                + " ELSE -amount_paise END) FROM ledger_entries WHERE society_id = ?", Long.class, t.id())), "ledger balances");
    }

    /** Rejecting by the id of one of its payments, as an older app would, rejects the whole transfer. */
    @Test
    void rejectingByOnePartRejectsTheWholeTransfer() throws Exception {
        Tenant t = configured();
        Bill[] bills = monthlyBills(t, 2);
        String id = body(submitSplit(resident(t), utr(), 300_000L, bills).andExpect(status().isOk())).get("id").asText();
        call(post(ADMIN + "/" + part(id, bills[0]) + "/reject"), admin(t, "ADMIN"), "{\"note\":\"Paid twice\"}")
                .andExpect(status().isOk());
        assertEquals(2, (int) asSystem(() -> jdbc.queryForObject(
                "SELECT count(*) FROM payments WHERE submission_id = ?::uuid AND status = 'FAILED'", Integer.class, id)));
    }

    /**
     * L2: an exact payment for this month's bill plus an extra. The preview names the credit and the older bill
     * it will pay; after confirm the credit pays that bill, and the collections report counts every rupee once.
     */
    @Test
    void anExtraBecomesCreditThatPaysTheOldestOpenBillAndIsCollectedOnce() throws Exception {
        Tenant t = configured();
        Bill[] bills = monthlyBills(t, 2); // [0] this month, [1] last month, both owing 3,000
        String id = body(call(post(RESIDENT + "/payments/submit"), resident(t), """
                {"paymentMethod":"UPI","utr":"%s","paymentDate":"%s","allocations":[{"billId":"%s","amountPaise":300000}],
                 "extraPaise":100000}""".formatted(utr(), AppTime.today(), bills[0].getId()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.amountPaise").value(400_000))
                .andExpect(jsonPath("$.extraPaise").value(100_000))).get("id").asText();

        call(get(ADMIN + "/" + id + "/confirm-preview"), admin(t, "ADMIN"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.extraPaise").value(100_000))
                .andExpect(jsonPath("$.creditPaise").value(100_000))
                .andExpect(jsonPath("$.creditPaysMonths[0]").value(bills[1].getBillingMonth().toString()));
        call(post(ADMIN + "/" + id + "/confirm"), admin(t, "ADMIN"), "{}").andExpect(status().isConflict());
        call(post(ADMIN + "/" + id + "/confirm"), admin(t, "ADMIN"), "{\"expectedCreditPaise\":100000}")
                .andExpect(status().isOk());

        assertEquals("PAID", fixtures.reload(bills[0]).getStatus());
        assertEquals(100_000L, fixtures.reload(bills[1]).getAmountPaidPaise(), "the credit paid the older bill");
        assertEquals("PARTIALLY_PAID", fixtures.reload(bills[1]).getStatus());
        assertEquals(0L, asSystem(() -> jdbc.queryForObject("SELECT COALESCE(SUM(CASE entry_type WHEN 'CREDIT' THEN amount_paise"
                + " ELSE -amount_paise END), 0) FROM ledger_entries WHERE society_id = ? AND account_type = 'RESIDENT_ADVANCE'",
                Long.class, t.id())), "no credit left over");
        assertEquals(400_000L, asSystem(() -> jdbc.queryForObject("SELECT SUM(amount_paise) FROM ledger_entries"
                + " WHERE society_id = ? AND account_type = 'BANK' AND entry_type = 'DEBIT'", Long.class, t.id())));

        call(get("/api/v1/admin/accounting/reports/collections"), admin(t, "ADMIN"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].totalCollectedPaise").value(400_000))
                .andExpect(jsonPath("$[0].keptAsCreditPaise").value(100_000))
                .andExpect(jsonPath("$[0].paidFromCreditPaise").value(100_000));
        // F2: the digest's query sees the 1,000 that came in as credit, and only that (not the credit it spent)
        assertEquals(100_000L, asTenant(t.id(), () -> ledgerEntryRepository.sumCreditFromBankSince(t.id(),
                java.time.ZonedDateTime.now().minusHours(1))));

        // The resident is told about the credit (the listener runs after commit, on another thread).
        long told = 0;
        for (int i = 0; i < 100 && told == 0; i++) {
            told = asSystem(() -> jdbc.queryForObject("SELECT count(*) FROM notifications WHERE society_id = ?"
                    + " AND user_id = ? AND body LIKE 'Rs. 1000.00 of your payment%held as credit%'", Long.class,
                    t.id(), t.resident().getId()));
            if (told == 0) Thread.sleep(100);
        }
        assertEquals(1L, told, "the resident's notification names the credit");
    }

    /** L2: an extra cannot be negative, and an extra alone (no bill) is not a submission. */
    @Test
    void anExtraMustBePositiveAndNeedsABill() throws Exception {
        Tenant t = configured();
        Bill bill = bill(t, 300_000L);
        call(post(RESIDENT + "/payments/submit"), resident(t), """
                {"paymentMethod":"UPI","utr":"%s","paymentDate":"%s","allocations":[{"billId":"%s","amountPaise":1000}],
                 "extraPaise":-1}""".formatted(utr(), AppTime.today(), bill.getId())).andExpect(status().isBadRequest());
        call(post(RESIDENT + "/payments/submit"), resident(t), """
                {"paymentMethod":"UPI","utr":"%s","paymentDate":"%s","allocations":[],"extraPaise":1000}"""
                .formatted(utr(), AppTime.today())).andExpect(status().isBadRequest());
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
        call(post(url + "/void").param("reason", "Wrong"), admin(t, "ADMIN"), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("waiting for confirmation")));
        // F4: same rule, and the message says what to do
        call(post(url + "/waive-late-fee").param("reason", "Wrong"), admin(t, "ADMIN"), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Confirm or reject the pending payment first, then waive the fee."));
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
