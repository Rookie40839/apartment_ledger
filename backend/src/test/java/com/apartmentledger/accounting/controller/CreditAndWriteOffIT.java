package com.apartmentledger.accounting.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static com.apartmentledger.config.rls.TestScopes.asTenant;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.service.AccountingScheduler;
import com.apartmentledger.accounting.service.AdvanceService;
import com.apartmentledger.accounting.service.LedgerService;
import com.apartmentledger.accounting.service.ReportService;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.email.EmailSender;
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
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** W4 on real PostgreSQL: credit pays old bills, collections count money once, dues can be written off. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class CreditAndWriteOffIT extends PostgresRedisIT {

    private static final String ADMIN = "/api/v1/admin/accounting";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AccountingScheduler scheduler;
    @Autowired private AdvanceService advanceService;
    @Autowired private ReportService reportService;
    @Autowired private LedgerService ledgerService;
    @MockBean private EmailSender emailSender;

    private final LocalDate thisMonth = AppTime.today().withDayOfMonth(1);

    private ResultActions as(Tenant t, String role, MockHttpServletRequestBuilder request, String body) throws Exception {
        request.header("Authorization", "Bearer " + jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of(role), "ADMIN", null));
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        return mockMvc.perform(request);
    }

    /** A tenant whose society charges a flat Rs. 50 late fee. */
    private Tenant tenant() {
        Tenant t = fixtures.tenant();
        asSystem(() -> jdbc.update("INSERT INTO billing_config (society_id, late_fee_type, late_fee_value_paise) VALUES (?, 'FLAT', 5000)"
                + " ON CONFLICT (society_id) DO UPDATE SET late_fee_type = 'FLAT', late_fee_value_paise = 5000", t.id()));
        return t;
    }

    /** A bill with its ledger pair, as generation posts it. */
    private Bill bill(Tenant t, long paise, LocalDate month) {
        Bill bill = fixtures.bill(t, paise, month);
        asTenant(t.id(), () -> {
            pair(t, bill, "ACCOUNTS_RECEIVABLE", "MAINTENANCE_INCOME", paise);
            return null;
        });
        return bill;
    }

    private void pair(Tenant t, Bill b, String debit, String credit, long paise) {
        ledgerService.recordEntry(t.id(), b.getFlatId(), b.getAptCode(), debit, "DEBIT", paise, "x", "BILL", b.getId(), null);
        ledgerService.recordEntry(t.id(), b.getFlatId(), b.getAptCode(), credit, "CREDIT", paise, "x", "BILL", b.getId(), null);
    }

    private void payCash(Tenant t, Bill bill, long paise) throws Exception {
        as(t, "ADMIN", post(ADMIN + "/payments/offline"), """
                {"billId":"%s","amountPaise":%d,"paymentMethod":"CASH","paymentDate":"%s"}""".formatted(bill.getId(), paise, AppTime.today()))
                .andExpect(status().isOk());
    }

    private void voidBill(Tenant t, Bill bill) throws Exception {
        as(t, "ADMIN", post(ADMIN + "/bills/" + bill.getId() + "/void").param("reason", "wrong flat"), null).andExpect(status().isOk());
    }

    private ResultActions writeOff(Tenant t, String role, Bill bill, long paise, String reason) throws Exception {
        return as(t, role, post(ADMIN + "/bills/" + bill.getId() + "/write-off"),
                "{\"amountPaise\":%d,\"reason\":\"%s\"}".formatted(paise, reason));
    }

    private void lateFees(Tenant t) {
        assertEquals(0, asTenant(t.id(), () -> scheduler.processLateFeesForSociety(t.id())));
    }

    private long credit(Tenant t) {
        return asTenant(t.id(), () -> advanceService.balance(t.id(), t.flat().getId()));
    }

    private long owedInDefaulters(Tenant t) {
        return asTenant(t.id(), () -> reportService.getDefaultersReport(t.id())).stream().mapToLong(r -> r.getTotalDuePaise()).sum();
    }

    private List<String> ledger(Bill bill, String reference) {
        return asSystem(() -> jdbc.queryForList("SELECT account_type || ' ' || entry_type || ' ' || amount_paise FROM ledger_entries "
                + "WHERE reference_id = ? AND reference_type = ? AND flat_id = ? ORDER BY 1", String.class, bill.getId(), reference, bill.getFlatId()));
    }

    private void assertBooksBalance(Tenant t) {
        assertTrue(asTenant(t.id(), () -> ledgerService.getBalanceSheet(t.id())).balanced());
    }

    @Test
    void creditFromAVoidPaysTheOldestBillsFirst_andStopsTheirLateFee() throws Exception {
        Tenant t = tenant();
        Bill newer = bill(t, 100_000, thisMonth.minusMonths(2));
        Bill oldest = bill(t, 100_000, thisMonth.minusMonths(3));
        Bill mistake = bill(t, 150_000, thisMonth.minusMonths(1));
        payCash(t, mistake, 120_000);

        voidBill(t, mistake);

        assertEquals("PAID", fixtures.reload(oldest).getStatus());
        assertEquals(20_000, fixtures.reload(newer).getAmountPaidPaise());
        assertEquals(0, credit(t));
        lateFees(t);
        assertEquals(0, fixtures.reload(oldest).getLateFeePaise());
        assertEquals(5_000, fixtures.reload(newer).getLateFeePaise());
        assertBooksBalance(t);
    }

    @Test
    void creditSkipsABillWhosePaymentIsWaiting() throws Exception {
        Tenant t = tenant();
        Bill waiting = bill(t, 100_000, thisMonth.minusMonths(3));
        Bill next = bill(t, 100_000, thisMonth.minusMonths(2));
        Bill mistake = bill(t, 50_000, thisMonth.minusMonths(1));
        payCash(t, mistake, 50_000 - 1);
        submit(t, waiting, 100_000);

        voidBill(t, mistake);

        assertEquals(0, fixtures.reload(waiting).getAmountPaidPaise());
        assertEquals(50_000 - 1, fixtures.reload(next).getAmountPaidPaise());
    }

    private void submit(Tenant t, Bill bill, long paise) throws Exception {
        String token = jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT", t.flat().getId());
        mockMvc.perform(post("/api/v1/resident/accounting/payments/submit").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"billId":"%s","amountPaise":%d,"paymentMethod":"UPI","utr":"%s","paymentDate":"%s"}""".formatted(
                        bill.getId(), paise, UUID.randomUUID().toString().replace("-", "").substring(0, 12), AppTime.today())))
                .andExpect(status().isOk());
    }

    @Test
    void creditPaysTheBillOnceItsWaitingPaymentIsRejected() throws Exception {
        Tenant t = tenant();
        Bill waiting = bill(t, 100_000, thisMonth.minusMonths(2));
        Bill mistake = bill(t, 150_000, thisMonth.minusMonths(1));
        payCash(t, mistake, 120_000);
        submit(t, waiting, 100_000);
        voidBill(t, mistake);
        assertEquals(120_000, credit(t));

        String id = asSystem(() -> jdbc.queryForObject("SELECT submission_id::text FROM payments WHERE bill_id = ?", String.class, waiting.getId()));
        as(t, "ADMIN", post(ADMIN + "/payments/" + id + "/reject"), "{\"note\":\"not in the bank\"}").andExpect(status().isOk());

        assertEquals("PAID", fixtures.reload(waiting).getStatus());
        assertEquals(20_000, credit(t));
        assertBooksBalance(t);
    }

    @Test
    void creditPaysABillWhoseWriteOffIsReversed() throws Exception {
        Tenant t = tenant();
        Bill bill = bill(t, 100_000, thisMonth.minusMonths(2));
        Bill mistake = bill(t, 150_000, thisMonth.minusMonths(1));
        writeOff(t, "ADMIN", bill, 100_000, "x").andExpect(status().isOk());
        payCash(t, mistake, 120_000);
        voidBill(t, mistake);
        assertEquals(120_000, credit(t));

        as(t, "ADMIN", post(ADMIN + "/bills/" + bill.getId() + "/write-off/reverse"), "{\"reason\":\"owner paid\"}").andExpect(status().isOk());

        assertEquals("PAID", fixtures.reload(bill).getStatus());
        assertEquals(20_000, credit(t));
        assertBooksBalance(t);
    }

    @Test
    void aWaiverAfterPayment_lowersWhatTheBillShowsAsPaid_andTheRestPaysAnotherBill() throws Exception {
        Tenant t = tenant();
        Bill late = bill(t, 100_000, thisMonth.minusMonths(3));
        lateFees(t);
        payCash(t, late, 105_000);
        Bill open = bill(t, 100_000, thisMonth.minusMonths(1));

        as(t, "ADMIN", post(ADMIN + "/bills/" + late.getId() + "/waive-late-fee").param("reason", "goodwill"), null).andExpect(status().isOk());

        Bill after = fixtures.reload(late);
        assertEquals("PAID", after.getStatus());
        assertEquals(after.getTotalPaise(), after.getAmountPaidPaise());
        assertEquals(5_000, fixtures.reload(open).getAmountPaidPaise());
        assertEquals(0, credit(t));
        assertBooksBalance(t);
    }

    @Test
    void collectionsCountTheSameMoneyOnce_afterAVoidAndANewBill() throws Exception {
        Tenant t = tenant();
        Bill wrong = bill(t, 100_000, thisMonth.minusMonths(1));
        payCash(t, wrong, 60_000);
        bill(t, 80_000, thisMonth);
        voidBill(t, wrong);

        as(t, "AUDITOR", get(ADMIN + "/reports/collections"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].totalCollectedPaise").value(60_000))
                .andExpect(jsonPath("$[0].paidFromCreditPaise").value(60_000))
                .andExpect(jsonPath("$[0].paymentsCount").value(1));
    }

    @Test
    void aFullWriteOff_closesTheBill_andAReversalRestoresIt() throws Exception {
        Tenant t = tenant();
        Bill bill = bill(t, 100_000, thisMonth.minusMonths(2));
        payCash(t, bill, 40_000);

        writeOff(t, "ADMIN", bill, 60_000, " Flat sold, owner abroad ").andExpect(status().isOk());

        Bill gone = fixtures.reload(bill);
        assertEquals("WRITTEN_OFF", gone.getStatus());
        assertEquals(60_000, gone.getWrittenOffPaise());
        assertEquals(40_000, gone.getAmountPaidPaise());
        assertEquals(List.of("ACCOUNTS_RECEIVABLE CREDIT 60000", "WRITE_OFF DEBIT 60000"), ledger(bill, "WRITE_OFF"));
        assertEquals(0, owedInDefaulters(t));
        lateFees(t);
        assertEquals(0, fixtures.reload(bill).getLateFeePaise());
        assertBooksBalance(t);
        assertEquals(60_000, asTenant(t.id(), () -> ledgerService.getProfitAndLoss(t.id(), AppTime.today(), AppTime.today()))
                .expenseBreakdownPaise().get("WRITE_OFF"));
        as(t, "AUDITOR", get(ADMIN + "/write-offs"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].reason").value("Flat sold, owner abroad"))
                .andExpect(jsonPath("$[0].writtenOffBy").value(t.admin().getFullName()));
        // The resident sees the amount on the bill, never the reason.
        String token = jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT", t.flat().getId());
        for (String path : List.of("bills/flat", "ledger")) {
            String seen = mockMvc.perform(get("/api/v1/resident/accounting/" + path).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertTrue(!seen.contains("owner abroad"), path);
            assertTrue(seen.contains("60000"), path);
        }

        as(t, "ADMIN", post(ADMIN + "/bills/" + bill.getId() + "/void").param("reason", "x"), null).andExpect(status().isBadRequest());

        as(t, "ADMIN", post(ADMIN + "/bills/" + bill.getId() + "/write-off/reverse"), "{\"reason\":\"owner paid\"}").andExpect(status().isOk());
        Bill back = fixtures.reload(bill);
        assertEquals("OVERDUE", back.getStatus());
        assertEquals(60_000, back.outstandingPaise());
        assertEquals(List.of("ACCOUNTS_RECEIVABLE DEBIT 60000", "WRITE_OFF CREDIT 60000"), ledger(bill, "WRITE_OFF_REVERSAL"));
        assertEquals(60_000, owedInDefaulters(t));
        assertBooksBalance(t);
        as(t, "ADMIN", post(ADMIN + "/bills/" + bill.getId() + "/write-off/reverse"), "{\"reason\":\"again\"}").andExpect(status().isBadRequest());
        as(t, "ADMIN", get(ADMIN + "/write-offs"), null).andExpect(jsonPath("$[0].reversalReason").value("owner paid"));
    }

    @Test
    void aPartialWriteOff_leavesTheRestDue_andPayingTheRestClosesTheBill() throws Exception {
        Tenant t = tenant();
        Bill bill = bill(t, 100_000, thisMonth.minusMonths(2));

        writeOff(t, "SUPER_ADMIN", bill, 30_000, "settled").andExpect(status().isOk());
        assertEquals("PENDING", fixtures.reload(bill).getStatus());
        assertEquals(70_000, owedInDefaulters(t));
        writeOff(t, "ADMIN", bill, 70_001, "too much").andExpect(status().isBadRequest());

        payCash(t, bill, 70_000);
        assertEquals("PAID", fixtures.reload(bill).getStatus());
        assertEquals(0, owedInDefaulters(t));
        lateFees(t);
        assertEquals(0, fixtures.reload(bill).getLateFeePaise());
        assertBooksBalance(t);
    }

    @Test
    void aWriteOffIsRefused_whileAPaymentWaits_byAccountants_andForAnotherSociety() throws Exception {
        Tenant t = tenant();
        Bill bill = bill(t, 100_000, thisMonth);
        writeOff(t, "ACCOUNTANT", bill, 100_000, "x").andExpect(status().isForbidden());
        writeOff(t, "AUDITOR", bill, 100_000, "x").andExpect(status().isForbidden());
        writeOff(fixtures.tenant(), "ADMIN", bill, 100_000, "x").andExpect(status().isNotFound());
        writeOff(t, "ADMIN", bill, 100_000, "  ").andExpect(status().isBadRequest());
        writeOff(t, "ADMIN", bill, 0, "x").andExpect(status().isBadRequest());

        submit(t, bill, 100_000);
        writeOff(t, "ADMIN", bill, 100_000, "x").andExpect(status().isConflict());
        assertEquals(0, fixtures.reload(bill).getWrittenOffPaise());
    }

    @Test
    void aManualJournalCannotTouchDuesOrCredit() throws Exception {
        Tenant t = tenant();
        for (String account : List.of("ACCOUNTS_RECEIVABLE", "RESIDENT_ADVANCE", "WRITE_OFF")) {
            as(t, "ADMIN", post(ADMIN + "/journal"), """
                    {"debitAccountType":"MANUAL","creditAccountType":"%s","amountPaise":1000,"description":"x","flatId":"%s"}"""
                    .formatted(account, t.flat().getId()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(containsString("write off the bill")));
        }
    }
}
