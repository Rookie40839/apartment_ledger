package com.apartmentledger.accounting.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.service.LedgerService;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.email.EmailSender;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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

/** The long lists a page at a time, and the figures the database now adds up, against a handful of rows known by heart. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class LongListsIT extends PostgresRedisIT {

    private static final String BASE = "/api/v1/admin/accounting";
    private static final String HELPDESK = "/api/v1/admin/helpdesk";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private BillRepository billRepository;
    @Autowired private FlatRepository flatRepository;
    @Autowired private LedgerService ledgerService;
    @Autowired private ObjectMapper json;
    @MockBean private EmailSender emailSender;

    private final LocalDate thisMonth = AppTime.today().withDayOfMonth(1);

    private String token(Tenant t, String role) {
        return "Bearer " + ("RESIDENT".equals(role)
                ? jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of(role), role, t.flat().getId())
                : jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of(role), "ADMIN", null));
    }

    private ResultActions read(Tenant t, String path) throws Exception {
        return mockMvc.perform(get(path).header("Authorization", token(t, "AUDITOR"))).andExpect(status().isOk());
    }

    private JsonNode body(Tenant t, String path) throws Exception {
        return json.readTree(read(t, path).andReturn().getResponse().getContentAsString());
    }

    /** One bill of 1,000 rupees per call, each in an earlier month than the last so they never clash. */
    private Bill bill(Tenant t, int monthsAgo, LocalDate due, String status, long paid, long writtenOff, String aptCode) {
        Bill b = fixtures.bill(t, 100_000L, thisMonth.minusMonths(monthsAgo));
        b.setDueDate(due);
        b.setStatus(status);
        b.setAmountPaidPaise(paid);
        b.setWrittenOffPaise(writtenOff);
        b.setAptCode(aptCode);
        return asSystem(() -> billRepository.saveAndFlush(b));
    }

    private Tenant societyWithOneBillOfEachKind() {
        Tenant t = fixtures.tenant();
        LocalDate later = AppTime.today().plusDays(5);
        LocalDate past = AppTime.today().minusDays(5);
        bill(t, 0, later, "PENDING", 0, 0, "ABC000001");
        bill(t, 1, past, "PENDING", 0, 0, "ABC000001");            // past due, not yet marked
        bill(t, 2, past, "OVERDUE", 0, 30_000, "ABC000002");
        bill(t, 3, later, "PARTIALLY_PAID", 40_000, 0, "ABC_00002");
        bill(t, 4, past, "PAID", 100_000, 0, "ABC000003");
        bill(t, 5, past, "VOID", 0, 0, "ABC000003");
        return t;
    }

    private long total(Tenant t, String query) throws Exception {
        return body(t, BASE + "/bills/page?" + query).get("total").asLong();
    }

    @Test
    void billFiltersSplitTheBillsTheWayTheAppsDo() throws Exception {
        Tenant t = societyWithOneBillOfEachKind();
        assertEquals(6, total(t, ""));
        assertEquals(1, total(t, "filter=PAID"));
        assertEquals(1, total(t, "filter=PENDING"));
        assertEquals(1, total(t, "filter=PARTIALLY_PAID"));
        assertEquals(2, total(t, "filter=OVERDUE"));
        assertEquals(4, total(t, "filter=DUE"));
        assertEquals(1, total(t, "filter=VOID"));
        assertEquals(1, total(t, "month=" + java.time.YearMonth.from(thisMonth)));
        assertEquals(2, total(t, "q=00003"));
        assertEquals(6, total(t, "q=abc"), "upper or lower case does not matter");
        assertEquals(1, total(t, "q=_0000"), "an underscore is only an underscore");
        assertEquals(0, total(t, "q=%25"), "a percent sign is only a percent sign");
        assertEquals(2, total(t, "aptCode=ABC000001&filter=DUE"));
    }

    @Test
    void theSummaryAddsUpTheSameBillsAsTheFilters() throws Exception {
        Tenant t = societyWithOneBillOfEachKind();
        read(t, BASE + "/bills/summary")
                .andExpect(jsonPath("$.count").value(5))
                .andExpect(jsonPath("$.billedPaise").value(500_000))
                .andExpect(jsonPath("$.collectedPaise").value(140_000))
                .andExpect(jsonPath("$.duePaise").value(330_000))
                .andExpect(jsonPath("$.overduePaise").value(170_000))
                .andExpect(jsonPath("$.months", hasSize(6)))
                .andExpect(jsonPath("$.months[0]").value(thisMonth.toString()));
        for (String filter : List.of("DUE", "OVERDUE")) {
            long sum = 0;
            for (JsonNode b : body(t, BASE + "/bills/page?filter=" + filter).get("items")) {
                sum += b.get("totalPaise").asLong() - b.get("amountPaidPaise").asLong() - b.get("writtenOffPaise").asLong();
            }
            assertEquals(body(t, BASE + "/bills/summary").get(filter.toLowerCase() + "Paise").asLong(), sum);
        }
        read(t, BASE + "/bills/summary?month=" + java.time.YearMonth.from(thisMonth))
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.billedPaise").value(100_000))
                .andExpect(jsonPath("$.months", hasSize(6)));
        // A month with no bills, and a society with none.
        read(t, BASE + "/bills/summary?month=1999-01").andExpect(jsonPath("$.billedPaise").value(0));
        read(fixtures.tenant(), BASE + "/bills/summary").andExpect(jsonPath("$.months", hasSize(0)));
    }

    @Test
    void pagesShowEveryBillOnceAndAPagePastTheEndIsTheLastOne() throws Exception {
        Tenant t = societyWithOneBillOfEachKind();
        List<String> ids = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            JsonNode found = body(t, BASE + "/bills/page?size=2&page=" + page);
            assertEquals(page, found.get("page").asInt());
            found.get("items").forEach(b -> ids.add(b.get("id").asText()));
        }
        assertEquals(6, ids.size());
        assertEquals(6, new HashSet<>(ids).size());
        read(t, BASE + "/bills/page?size=4&page=9").andExpect(jsonPath("$.page").value(1)).andExpect(jsonPath("$.items", hasSize(2)));
        for (String bad : List.of("page=-1", "size=0", "size=201", "month=abc", "filter=NOPE")) {
            mockMvc.perform(get(BASE + "/bills/page?" + bad).header("Authorization", token(t, "ADMIN")))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void theNewListsShowOnlyTheCallersSocietyAndNotToResidents() throws Exception {
        Tenant a = societyWithOneBillOfEachKind();
        Tenant b = fixtures.tenant();
        String complaint = complaint(a, "OPEN", null, null);
        for (String path : List.of("/bills/page", "/payments/page", "/expenses/page")) {
            read(b, BASE + path).andExpect(jsonPath("$.total").value(0)).andExpect(jsonPath("$.items", hasSize(0)));
        }
        read(b, BASE + "/bills/flats").andExpect(jsonPath("$", hasSize(0)));
        read(b, BASE + "/flats").andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].flatId").value(b.flat().getId().toString()));
        read(b, BASE + "/bills/page?flatId=" + a.flat().getId()).andExpect(jsonPath("$.total").value(0));
        read(b, HELPDESK + "/complaints/page").andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(get(HELPDESK + "/complaints/" + complaint).header("Authorization", token(b, "ADMIN")))
                .andExpect(status().is4xxClientError());
        for (String path : List.of(BASE + "/bills/page", BASE + "/bills/summary", BASE + "/bills/flats", BASE + "/flats", BASE + "/payments/page",
                BASE + "/expenses/page", HELPDESK + "/complaints/page", HELPDESK + "/complaints/" + complaint)) {
            mockMvc.perform(get(path).header("Authorization", token(a, "RESIDENT"))).andExpect(status().isForbidden());
        }
    }

    /** The bug: a society that had not billed yet got an empty list, so no apartment could be picked. */
    @Test
    void everyFlatCanBePickedEvenOneWithoutBills() throws Exception {
        Tenant t = fixtures.tenant();
        String label = t.flat().label();
        Flat vacant = asSystem(() -> flatRepository.saveAndFlush(Flat.builder().societyId(t.id()).block("Z").flatNumber("909")
                .status("VACANT").build()));
        JsonNode flats = body(t, BASE + "/flats");
        assertEquals(2, flats.size());
        for (JsonNode f : flats) {
            boolean lived = f.get("flatId").asText().equals(t.flat().getId().toString());
            assertEquals(lived ? label : "Z-909", f.get("label").asText());
            assertEquals(lived ? t.resident().getAptCode() : "null", f.get("aptCode").asText());
        }
        read(t, BASE + "/bills/flats").andExpect(jsonPath("$", hasSize(0)));

        bill(t, 0, AppTime.today().plusDays(5), "PENDING", 0, 0, "UNASSIGNED");
        read(t, BASE + "/bills/page?filter=DUE&flatId=" + t.flat().getId()).andExpect(jsonPath("$.total").value(1));
        read(t, BASE + "/bills/page?filter=DUE&flatId=" + vacant.getId()).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void billedFlatsComeNewestCodeFirst() throws Exception {
        Tenant t = societyWithOneBillOfEachKind();
        read(t, BASE + "/bills/flats").andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[0].aptCode").value("ABC000001"))
                .andExpect(jsonPath("$[0].flatId").value(t.flat().getId().toString()));
    }

    @Test
    void paymentsComeWithWhoEnteredThemAndCanLeaveOutTheUndecidedOnes() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 300_000L, thisMonth);
        for (int i = 0; i < 2; i++) { // the second, the same amount again, is held as FLAGGED
            mockMvc.perform(post(BASE + "/payments/offline").header("Authorization", token(t, "ADMIN"))
                    .contentType(MediaType.APPLICATION_JSON).content("""
                            {"billId":"%s","amountPaise":100000,"paymentMethod":"CASH","paymentDate":"%s"}"""
                            .formatted(bill.getId(), AppTime.today()))).andExpect(status().isOk());
        }
        read(t, BASE + "/payments/page").andExpect(jsonPath("$.total").value(2));
        read(t, BASE + "/payments/page?decidedOnly=true").andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].status").value("CONFIRMED"))
                .andExpect(jsonPath("$.items[0].enteredBy.name").value(t.admin().getFullName()));
    }

    @Test
    void expensesAreSummedOverEveryPageAndByCategory() throws Exception {
        Tenant t = fixtures.tenant();
        JsonNode categories = body(t, BASE + "/expenses/categories");
        String water = categories.get(0).get("id").asText();
        String power = categories.get(1).get("id").asText();
        asSystem(() -> {
            for (Object[] e : new Object[][] {{water, 100L, false}, {water, 200L, false}, {power, 400L, false}, {water, 800L, true}}) {
                jdbc.update("""
                        INSERT INTO expenses (id, society_id, category_id, expense_date, amount_paise, description, is_recurring, deleted, created_by, created_at)
                        VALUES (gen_random_uuid(), ?, ?::uuid, ?, ?, 'x', false, ?, ?, now())""",
                        t.id(), e[0], thisMonth, e[1], e[2], t.admin().getId());
            }
            return null;
        });
        read(t, BASE + "/expenses/page?size=1").andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.total").value(3)).andExpect(jsonPath("$.totalPaise").value(700));
        read(t, BASE + "/expenses/page?categoryId=" + water)
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.totalPaise").value(300));
    }

    private String complaint(Tenant t, String status, Double resolvedAfterHours, Double closedAfterHours) {
        return asSystem(() -> {
            UUID category = jdbc.query("SELECT id FROM complaint_categories WHERE society_id = ? LIMIT 1",
                    (rs, i) -> rs.getObject(1, UUID.class), t.id()).stream().findFirst().orElseGet(() -> {
                        UUID id = UUID.randomUUID();
                        jdbc.update("INSERT INTO complaint_categories (id, society_id, name) VALUES (?, ?, 'Water')", id, t.id());
                        return id;
                    });
            UUID id = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO complaints (id, society_id, ticket_id, resident_id, apt_code, flat_id, category_id, title,
                                            description, status, created_at, updated_at, resolved_at, closed_at)
                    SELECT ?, ?, ?, ?, ?, ?, ?, 'Leak', 'It leaks', ?, s, s,
                           s + ?::float8 * interval '1 hour', s + ?::float8 * interval '1 hour'
                      FROM (SELECT now() - interval '60 hours' AS s) start""",
                    id, t.id(), "T-" + id.toString().substring(0, 12), t.resident().getId(), t.resident().getAptCode(),
                    t.flat().getId(), category, status, resolvedAfterHours, closedAfterHours);
            return id.toString();
        });
    }

    @Test
    void complaintsByStatusAndTheAnalyticsAgree() throws Exception {
        Tenant t = fixtures.tenant();
        String open = complaint(t, "OPEN", null, null);
        complaint(t, "IN_PROGRESS", null, null);
        complaint(t, "RESOLVED", 10.9, null);
        complaint(t, "CLOSED", 21.0, 30.0);
        complaint(t, "CLOSED", 1.0, 1.0); // closed without work: never resolved, so it must not count as one hour
        read(t, HELPDESK + "/complaints/page").andExpect(jsonPath("$.total").value(5));
        read(t, HELPDESK + "/complaints/page?status=ACTIVE").andExpect(jsonPath("$.total").value(2));
        read(t, HELPDESK + "/complaints/page?status=CLOSED").andExpect(jsonPath("$.total").value(2));
        read(t, HELPDESK + "/complaints/page?q=" + t.resident().getAptCode().toLowerCase()).andExpect(jsonPath("$.total").value(5));
        read(t, HELPDESK + "/complaints/page?categoryId=" + UUID.randomUUID()).andExpect(jsonPath("$.total").value(0));
        read(t, HELPDESK + "/complaints/" + open).andExpect(jsonPath("$.title").value("Leak"));
        JsonNode analytics = body(t, HELPDESK + "/analytics");
        assertEquals(5, analytics.get("totalComplaints").asLong());
        assertEquals(1, analytics.get("openComplaints").asLong());
        assertEquals(1, analytics.get("inProgressComplaints").asLong());
        assertEquals(1, analytics.get("resolvedComplaints").asLong());
        assertEquals(2, analytics.get("closedComplaints").asLong());
        assertEquals(15.5, analytics.get("averageResolutionTimeHours").asDouble(), "whole hours: (10 + 21) / 2");
        assertEquals(1, analytics.get("openComplaintsByCategory").size());
        assertEquals(0.0, body(fixtures.tenant(), HELPDESK + "/analytics").get("averageResolutionTimeHours").asDouble());
    }

    @Test
    void theDashboardCountsOverdueMoneyAndOpenComplaints() throws Exception {
        Tenant t = societyWithOneBillOfEachKind();
        complaint(t, "OPEN", null, null);
        complaint(t, "IN_PROGRESS", null, null);
        complaint(t, "RESOLVED", 1.0, null);
        read(t, "/api/v1/dashboard/admin").andExpect(jsonPath("$.totalOverdueAmount").value(170_000))
                .andExpect(jsonPath("$.openComplaints").value(2)).andExpect(jsonPath("$.pendingApprovalCount").value(0));
    }

    @Test
    void theTrialBalanceAndTheLedgerDownloadHaveEveryEntryOfThisSocietyOnly() throws Exception {
        Tenant t = fixtures.tenant();
        Tenant other = fixtures.tenant();
        asSystem(() -> {
            for (Tenant x : List.of(t, other)) {
                for (int i = 0; i < 3; i++) {
                    ledgerService.recordEntry(x.id(), null, null, "BANK", "DEBIT", 500L, "in " + i, "JOURNAL", null, null);
                    ledgerService.recordEntry(x.id(), null, null, "MANUAL", "CREDIT", 500L, "in " + i, null, null, null);
                }
            }
            return ledgerService.recordEntry(t.id(), null, null, "BANK", "CREDIT", 200L, "out", "JOURNAL", null, null);
        });
        read(t, BASE + "/ledger/trial-balance").andExpect(jsonPath("$.totalDebits").value(1500))
                .andExpect(jsonPath("$.totalCredits").value(1700))
                .andExpect(jsonPath("$.accountBalancesPaise.BANK").value(1300))
                .andExpect(jsonPath("$.accountBalancesPaise.MANUAL").value(-1500));
        read(fixtures.tenant(), BASE + "/ledger/trial-balance").andExpect(jsonPath("$.totalDebits").value(0));

        var response = read(t, BASE + "/ledger/export").andReturn().getResponse();
        byte[] file = response.getContentAsByteArray();
        assertEquals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", response.getContentType());
        assertEquals(file.length, Integer.parseInt(response.getHeader("Content-Length")));
        assertTrue(response.getHeader("Content-Disposition").contains("ledger_report.xlsx"));
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(file))) {
            assertEquals(7, book.getSheetAt(0).getLastRowNum());
            assertEquals("out", book.getSheetAt(0).getRow(1).getCell(4).getStringCellValue(), "newest first");
            assertEquals(2.0, book.getSheetAt(0).getRow(1).getCell(3).getNumericCellValue());
        }
    }

    @Test
    void theOldWholeListRefusesRatherThanCutShortWhenThereAreTooMany() throws Exception {
        Tenant t = fixtures.tenant();
        read(t, HELPDESK + "/complaints").andExpect(jsonPath("$", hasSize(0)));
        String first = complaint(t, "CLOSED", null, null);
        asSystem(() -> jdbc.update("""
                INSERT INTO complaints (id, society_id, ticket_id, resident_id, apt_code, flat_id, category_id, title, description, status, created_at, updated_at)
                SELECT gen_random_uuid(), society_id, left(ticket_id, 8) || n, resident_id, apt_code, flat_id, category_id, title, description, status, created_at, updated_at
                  FROM complaints, generate_series(1, 5000) n WHERE id = ?::uuid""", first));
        mockMvc.perform(get(HELPDESK + "/complaints").header("Authorization", token(t, "ADMIN")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message", containsString("update the app")));
        read(t, HELPDESK + "/complaints/page").andExpect(jsonPath("$.total").value(5001));
    }
}
