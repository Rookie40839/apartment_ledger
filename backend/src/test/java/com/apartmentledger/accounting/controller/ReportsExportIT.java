package com.apartmentledger.accounting.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.ExpenseCategory;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.ExpenseCategoryRepository;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.IndianFormat;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** FT4: report exports agree with the JSON reports; filters stay in the caller's society; ledger PDF is own-flat only. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class ReportsExportIT extends PostgresRedisIT {

    private static final String BASE = "/api/v1/admin/accounting";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private FlatRepository flatRepository;
    @Autowired private BillRepository billRepository;
    @Autowired private ExpenseCategoryRepository categoryRepository;

    private String staff(Tenant t, String role) {
        return "Bearer " + jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of(role), "ADMIN", null);
    }

    private String resident(Tenant t, UUID flatId) {
        return "Bearer " + jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT", flatId);
    }

    private MvcResult call(MockHttpServletRequestBuilder req, String auth, String json, int expected) throws Exception {
        if (json != null) req = req.contentType(MediaType.APPLICATION_JSON).content(json);
        return mockMvc.perform(req.header("Authorization", auth)).andExpect(status().is(expected)).andReturn();
    }

    private JsonNode json(MvcResult r) throws Exception {
        return objectMapper.readTree(r.getResponse().getContentAsString());
    }

    private static String pdfText(MvcResult r) throws Exception {
        assertEquals(MediaType.APPLICATION_PDF_VALUE, r.getResponse().getContentType());
        PdfReader reader = new PdfReader(r.getResponse().getContentAsByteArray());
        try {
            StringBuilder text = new StringBuilder();
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                text.append(extractor.getTextFromPage(page)).append('\n');
            }
            return text.toString();
        } finally {
            reader.close();
        }
    }

    private static Workbook xlsx(MvcResult r) throws Exception {
        assertTrue(r.getResponse().getContentType().startsWith("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        return new XSSFWorkbook(new ByteArrayInputStream(r.getResponse().getContentAsByteArray()));
    }

    /** Paise in the numeric cell of the row whose first cell is exactly the label. */
    private static long rowAmount(Sheet sheet, String label, int column) {
        for (Row row : sheet) {
            Cell first = row.getCell(0);
            if (first != null && first.getCellType() == CellType.STRING && label.equals(first.getStringCellValue())) {
                return Math.round(row.getCell(column).getNumericCellValue() * 100);
            }
        }
        throw new AssertionError("No row labelled " + label);
    }

    /** Sum of a numeric column below the header row, in paise. */
    private static long columnSum(Sheet sheet, int column) {
        long sum = 0;
        for (Row row : sheet) {
            if (row.getRowNum() == 0) continue;
            sum += Math.round(row.getCell(column).getNumericCellValue() * 100);
        }
        return sum;
    }

    /** Tenant A: flat A-101 owes and has paid; a second flat B-201 owes too. Two expense categories. */
    private record Seed(Tenant t, Flat flatB, ExpenseCategory repairs, ExpenseCategory power) {}

    private Seed seed() throws Exception {
        Tenant t = fixtures.tenant();
        Flat flatB = asSystem(() -> flatRepository.save(Flat.builder().societyId(t.id()).flatNumber("201").block("B")
                .floor(2).status("OCCUPIED").build()));
        LocalDate lastMonth = AppTime.today().withDayOfMonth(1).minusMonths(1);
        fixtures.bill(t, 250_000L, lastMonth);                       // A-101 overdue Rs. 2,500.00
        asSystem(() -> {                                              // B-201 overdue Rs. 1,23,456.78
            Bill b = new Bill();
            b.setSocietyId(t.id());
            b.setFlatId(flatB.getId());
            b.setAptCode(t.resident().getAptCode().substring(0, 3) + "201");
            b.setBillingMonth(lastMonth);
            b.setBaseAmountPaise(12_345_678L);
            b.setTotalPaise(12_345_678L);
            b.setDueDate(lastMonth.plusDays(9));
            b.setCreatedBy(t.admin().getId());
            return billRepository.save(b);
        });
        // A special charge of Rs. 12,34,567.00 on A-101, part paid (Rs. 34,567.00): ledger income, receivable and bank.
        // Due today: the P&L counts it in the month it is due, which must not be next month at a month end.
        JsonNode charge = json(call(post(BASE + "/bills/special"), staff(t, "ADMIN"), "{\"flatId\":\"" + t.flat().getId()
                + "\",\"title\":\"Facade repair\",\"amountPaise\":123456700,\"dueDate\":\"" + AppTime.today() + "\"}", 200));
        call(post(BASE + "/payments/offline"), staff(t, "ACCOUNTANT"), "{\"billId\":\"" + charge.get("id").asText()
                + "\",\"amountPaise\":3456700,\"paymentMethod\":\"CASH\",\"paymentDate\":\"" + AppTime.today() + "\"}", 200);

        ExpenseCategory repairs = category(t, "Repairs");
        ExpenseCategory power = category(t, "Electricity");
        expense(t, repairs, AppTime.today().minusDays(2), 1_050_000L, "Pump motor");
        expense(t, repairs, AppTime.today().minusDays(1), 99_950L, "Washers");
        expense(t, power, AppTime.today().minusDays(1), 4_321_000L, "Common area");
        expense(t, power, AppTime.today().minusDays(40), 777_700L, "Outside the range");
        return new Seed(t, flatB, repairs, power);
    }

    private ExpenseCategory category(Tenant t, String name) {
        return asSystem(() -> {
            ExpenseCategory c = new ExpenseCategory();
            c.setSocietyId(t.id());
            c.setName(name);
            return categoryRepository.save(c);
        });
    }

    private void expense(Tenant t, ExpenseCategory c, LocalDate date, long paise, String description) throws Exception {
        call(post(BASE + "/expenses"), staff(t, "ADMIN"), "{\"categoryId\":\"" + c.getId() + "\",\"expenseDate\":\"" + date
                + "\",\"amountPaise\":" + paise + ",\"vendor\":\"Local vendor\",\"description\":\"" + description + "\"}", 200);
    }

    // ---- RP-003 + CS-005: expenses ----

    @Test
    void theExpenseReportIsItemisedPerCategory_andItsPdfAndXlsxShowTheSameTotals() throws Exception {
        Seed s = seed();
        String range = "?from=" + AppTime.today().minusDays(7) + "&to=" + AppTime.today();
        String auditor = staff(s.t(), "AUDITOR");

        JsonNode report = json(call(get(BASE + "/reports/expenses" + range), auditor, null, 200));
        assertEquals(5_470_950L, report.get("totalPaise").asLong(), "the expense 40 days ago is outside the range");
        assertEquals(3, report.get("expenseCount").asInt());
        assertEquals("Electricity", report.get("categories").get(0).get("categoryName").asText());
        assertEquals(4_321_000L, report.get("categories").get(0).get("totalPaise").asLong());
        assertEquals("Repairs", report.get("categories").get(1).get("categoryName").asText());
        assertEquals(1_149_950L, report.get("categories").get(1).get("totalPaise").asLong());
        assertEquals(2, report.get("categories").get(1).get("items").size());

        try (Workbook book = xlsx(call(get(BASE + "/reports/expenses/export" + range), auditor, null, 200))) {
            Sheet sheet = book.getSheetAt(0);
            assertEquals(report.get("totalPaise").asLong(), rowAmount(sheet, "Total", 4));
            assertEquals(1_149_950L, rowAmount(sheet, "Repairs subtotal", 4));
            assertEquals("##\\,##0.00", sheet.getRow(3).getCell(4).getCellStyle().getDataFormatString(),
                    "Indian grouping for Rs. 43,210.00");
        }

        String pdf = pdfText(call(get(BASE + "/reports/expenses/pdf" + range), auditor, null, 200));
        assertTrue(pdf.contains(IndianFormat.amount(report.get("totalPaise").asLong())), pdf);   // 54,709.50
        assertTrue(pdf.contains("11,499.50"), pdf);
        assertTrue(pdf.contains("Pump motor"), pdf);
        assertFalse(pdf.contains("Outside the range"), pdf);

        JsonNode repairsOnly = json(call(get(BASE + "/reports/expenses" + range + "&categoryId=" + s.repairs().getId()),
                auditor, null, 200));
        assertEquals(1_149_950L, repairsOnly.get("totalPaise").asLong());
    }

    @Test
    void expenseReportInputsAreChecked() throws Exception {
        Seed s = seed();
        Tenant other = fixtures.tenant();
        String today = AppTime.today().toString();
        call(get(BASE + "/reports/expenses?from=" + today + "&to=" + today + "&categoryId=" + s.repairs().getId()),
                staff(other, "ADMIN"), null, 404);
        call(get(BASE + "/reports/expenses?from=" + today + "&to=" + AppTime.today().minusDays(1)), staff(s.t(), "ADMIN"), null, 400);
        call(get(BASE + "/reports/expenses?from=" + today + "&to=" + today), resident(s.t(), s.t().flat().getId()), null, 403);
    }

    // ---- RP-007 + CS-005: collections and defaulters ----

    @Test
    void defaultersAndCollectionsFilterByBlockAndFlat_andExportsAgreeWithJson() throws Exception {
        Seed s = seed();
        String admin = staff(s.t(), "ACCOUNTANT");

        JsonNode all = json(call(get(BASE + "/reports/defaulters"), admin, null, 200));
        assertEquals(2, all.size());
        long allDue = 0;
        for (JsonNode row : all) allDue += row.get("totalDuePaise").asLong();
        assertEquals(12_595_678L, allDue);

        JsonNode blockB = json(call(get(BASE + "/reports/defaulters?block=b"), admin, null, 200));
        assertEquals(1, blockB.size());
        assertEquals(s.flatB().getId().toString(), blockB.get(0).get("flatId").asText());
        assertEquals(1, json(call(get(BASE + "/reports/defaulters?flatId=" + s.t().flat().getId()), admin, null, 200)).size());
        assertEquals(0, json(call(get(BASE + "/reports/defaulters?block=B&flatId=" + s.t().flat().getId()), admin, null, 200)).size());

        try (Workbook book = xlsx(call(get(BASE + "/reports/defaulters/export"), admin, null, 200))) {
            assertEquals(allDue, columnSum(book.getSheetAt(0), 1));
        }
        String pdf = pdfText(call(get(BASE + "/reports/defaulters/pdf"), admin, null, 200));
        assertTrue(pdf.contains(IndianFormat.amount(allDue)), pdf);          // 1,25,956.78
        String pdfB = pdfText(call(get(BASE + "/reports/defaulters/pdf?block=B"), admin, null, 200));
        assertTrue(pdfB.contains("Block B"), pdfB);
        assertTrue(pdfB.contains("1,23,456.78"), pdfB);
        assertFalse(pdfB.contains("2,500.00"), pdfB);

        JsonNode collections = json(call(get(BASE + "/reports/collections?block=A"), admin, null, 200));
        assertEquals(1, collections.size());
        assertEquals(3_456_700L, collections.get(0).get("totalCollectedPaise").asLong());
        try (Workbook book = xlsx(call(get(BASE + "/reports/collections/export?block=A"), admin, null, 200))) {
            assertEquals(3_456_700L, columnSum(book.getSheetAt(0), 1));
        }
        assertTrue(pdfText(call(get(BASE + "/reports/collections/pdf?block=A"), admin, null, 200)).contains("34,567.00"));
        assertEquals(0, json(call(get(BASE + "/reports/collections?block=B"), admin, null, 200)).size());
    }

    @Test
    void filtersMustNameABlockOrFlatOfTheCallersSociety() throws Exception {
        Seed s = seed();
        Tenant other = fixtures.tenant();
        String otherAdmin = staff(other, "ADMIN");
        call(get(BASE + "/reports/defaulters?flatId=" + s.flatB().getId()), otherAdmin, null, 404);
        call(get(BASE + "/reports/collections?flatId=" + s.t().flat().getId()), otherAdmin, null, 404);
        call(get(BASE + "/reports/defaulters/pdf?flatId=" + s.flatB().getId()), otherAdmin, null, 404);
        call(get(BASE + "/reports/collections/export?flatId=" + s.flatB().getId()), otherAdmin, null, 404);
        call(get(BASE + "/reports/defaulters?block=B"), otherAdmin, null, 404);   // their society has only block A
        call(get(BASE + "/reports/defaulters?flatId=" + UUID.randomUUID()), staff(s.t(), "ADMIN"), null, 404);
    }

    // ---- CS-005: P&L and balance sheet ----

    @Test
    void incomeAndExpenditureAndBalanceSheetExportsMatchTheJson() throws Exception {
        Seed s = seed();
        String auditor = staff(s.t(), "AUDITOR");
        String range = "?from=" + AppTime.today().minusDays(60) + "&to=" + AppTime.today();

        JsonNode pnl = json(call(get(BASE + "/reports/pnl" + range), auditor, null, 200));
        long income = pnl.get("totalIncomePaise").asLong();
        long spent = pnl.get("totalExpensePaise").asLong();
        assertEquals(123_456_700L, income);
        assertEquals(6_248_650L, spent);
        try (Workbook book = xlsx(call(get(BASE + "/reports/pnl/export" + range), auditor, null, 200))) {
            Sheet sheet = book.getSheetAt(0);
            assertEquals(income, rowAmount(sheet, "Total income", 1));
            assertEquals(spent, rowAmount(sheet, "Total expenditure", 1));
            assertEquals(pnl.get("netSurplusPaise").asLong(), rowAmount(sheet, "Net surplus", 1));
        }
        String pnlPdf = pdfText(call(get(BASE + "/reports/pnl/pdf" + range), auditor, null, 200));
        assertTrue(pnlPdf.contains("12,34,567.00"), pnlPdf);
        assertTrue(pnlPdf.contains("62,486.50"), pnlPdf);
        assertTrue(pnlPdf.contains(IndianFormat.amount(pnl.get("netSurplusPaise").asLong())), pnlPdf);   // 11,72,080.50

        JsonNode bs = json(call(get(BASE + "/reports/balance-sheet"), auditor, null, 200));
        long assets = bs.get("totalAssetsPaise").asLong();
        try (Workbook book = xlsx(call(get(BASE + "/reports/balance-sheet/export"), auditor, null, 200))) {
            Sheet sheet = book.getSheetAt(0);
            assertEquals(assets, rowAmount(sheet, "Total assets", 1));
            assertEquals(bs.get("totalLiabilitiesAndEquityPaise").asLong(), rowAmount(sheet, "Total liabilities and funds", 1));
        }
        assertTrue(pdfText(call(get(BASE + "/reports/balance-sheet/pdf"), auditor, null, 200))
                .contains(IndianFormat.amount(assets)));
        call(get(BASE + "/reports/balance-sheet/pdf"), resident(s.t(), s.t().flat().getId()), null, 403);
    }

    // ---- RES-04: a resident's own statement ----

    @Test
    void aResidentGetsOnlyTheirOwnFlatsStatement() throws Exception {
        Seed s = seed();
        UUID flatA = s.t().flat().getId();

        JsonNode ledger = json(call(get("/api/v1/resident/accounting/ledger"), resident(s.t(), flatA), null, 200));
        assertNotNull(ledger.get(0));
        long balance = ledger.get(ledger.size() - 1).get("runningBalancePaise").asLong();
        assertEquals(120_000_000L, balance);   // 12,34,567.00 charged less 34,567.00 paid

        String mine = pdfText(call(get("/api/v1/resident/accounting/ledger/pdf"), resident(s.t(), flatA), null, 200));
        assertTrue(mine.contains("Flat A-101"), mine);
        assertTrue(mine.contains("Facade repair"), mine);
        assertTrue(mine.contains("Rs. " + IndianFormat.amount(balance)), mine);   // Rs. 12,00,000.00

        // The flat comes only from the token: asking for flat A as flat B's resident still gives B's statement.
        String theirs = pdfText(call(get("/api/v1/resident/accounting/ledger/pdf?flatId=" + flatA),
                resident(s.t(), s.flatB().getId()), null, 200));
        assertTrue(theirs.contains("Flat B-201"), theirs);
        assertFalse(theirs.contains("Facade repair"), theirs);
        assertFalse(theirs.contains("12,34,567.00"), theirs);

        // A resident of another society whose token names flat A gets 404, not flat A's statement.
        Tenant other = fixtures.tenant();
        call(get("/api/v1/resident/accounting/ledger/pdf"), resident(other, flatA), null, 404);
        call(get("/api/v1/resident/accounting/ledger/pdf"), staff(s.t(), "ADMIN"), null, 403);
    }
}
