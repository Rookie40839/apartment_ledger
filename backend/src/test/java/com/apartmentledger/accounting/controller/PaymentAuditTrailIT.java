package com.apartmentledger.accounting.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.service.SesEmailService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import java.io.ByteArrayInputStream;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** V3 end to end: who entered and who confirmed each payment, and that an auditor can read it but not act. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class PaymentAuditTrailIT extends PostgresRedisIT {

    private static final String BASE = "/api/v1/admin/accounting";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbc;
    @MockBean private SesEmailService sesEmailService;

    private ResultActions call(MockHttpServletRequestBuilder request, Tenant t, String role, String body) throws Exception {
        String token = "RESIDENT".equals(role)
                ? jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of(role), role, t.flat().getId())
                : jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of(role), "ADMIN", null);
        request.header("Authorization", "Bearer " + token);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        return mockMvc.perform(request);
    }

    private static String offline(Bill bill) {
        return """
                {"billId":"%s","amountPaise":100000,"paymentMethod":"CASH","paymentDate":"%s"}"""
                .formatted(bill.getId(), AppTime.today());
    }

    private static String submission(Bill bill) {
        return """
                {"billId":"%s","amountPaise":50000,"paymentMethod":"UPI","utr":"412345678901","paymentDate":"%s"}"""
                .formatted(bill.getId(), AppTime.today());
    }

    @Test
    void anOfflineEntryIsConfirmedByWhoRecordedItUnlessItIsHeld() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 300_000L, AppTime.today().withDayOfMonth(1));
        call(post(BASE + "/payments/offline"), t, "ADMIN", offline(bill)).andExpect(status().isOk());
        String admin = t.admin().getFullName();
        call(get(BASE + "/payments"), t, "AUDITOR", null).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].enteredBy.name").value(admin))
                .andExpect(jsonPath("$[0].enteredBy.role").value(t.admin().getRole()))
                .andExpect(jsonPath("$[0].enteredBy.at").exists())
                .andExpect(jsonPath("$[0].confirmedBy.name").value(admin))
                .andExpect(jsonPath("$[0].confirmedBy.at").exists())
                .andExpect(jsonPath("$[0].rejectedBy").value(nullValue()));

        // The same amount again within five minutes is held: entered, but not confirmed by anyone yet.
        call(post(BASE + "/payments/offline"), t, "ADMIN", offline(bill)).andExpect(status().isOk());
        call(get(BASE + "/payments/flagged"), t, "AUDITOR", null).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].enteredBy.name").value(admin))
                .andExpect(jsonPath("$[0].confirmedBy").value(nullValue()));
        assertEquals(1, (int) asSystem(() -> jdbc.queryForObject(
                "SELECT count(*) FROM payments WHERE society_id = ? AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL",
                Integer.class, t.id())));
    }

    @Test
    void aResidentsSubmissionNamesTheResident() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 300_000L, AppTime.today().withDayOfMonth(1));
        call(post("/api/v1/resident/accounting/payments/submit"), t, "RESIDENT", submission(bill)).andExpect(status().isOk());
        call(get(BASE + "/payments/submitted"), t, "AUDITOR", null).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].enteredBy.name").value(t.resident().getFullName()))
                .andExpect(jsonPath("$[0].enteredBy.role").value("RESIDENT"))
                .andExpect(jsonPath("$[0].confirmedBy").value(nullValue()));
    }

    @Test
    void anAuditorReadsButCannotAct() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 300_000L, AppTime.today().withDayOfMonth(1));
        call(post("/api/v1/resident/accounting/payments/submit"), t, "RESIDENT", submission(bill)).andExpect(status().isOk());
        String id = asSystem(() -> jdbc.queryForObject(
                "SELECT id FROM payment_submissions WHERE society_id = ?", String.class, t.id()));
        for (String path : List.of("/payments", "/payments/submitted", "/payments/flagged")) {
            call(get(BASE + path), t, "AUDITOR", null).andExpect(status().isOk());
        }
        call(post(BASE + "/payments/" + id + "/confirm"), t, "AUDITOR", null).andExpect(status().isForbidden());
        call(post(BASE + "/payments/" + id + "/reject"), t, "AUDITOR", "{\"note\":\"no\"}").andExpect(status().isForbidden());
        call(post(BASE + "/payments/offline"), t, "AUDITOR", offline(bill)).andExpect(status().isForbidden());
    }

    @Test
    void theCollectionsExportsNameThem() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 300_000L, AppTime.today().withDayOfMonth(1));
        call(post(BASE + "/payments/offline"), t, "ADMIN", offline(bill)).andExpect(status().isOk());
        String who = t.admin().getFullName() + " (" + t.admin().getRole().replace('_', ' ') + ")";
        call(get(BASE + "/reports/collections"), t, "AUDITOR", null)
                .andExpect(jsonPath("$[0].enteredBy", hasItem(who))).andExpect(jsonPath("$[0].confirmedBy", hasItem(who)));

        byte[] xlsx = call(get(BASE + "/reports/collections/export"), t, "AUDITOR", null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            Row header = book.getSheetAt(0).getRow(0);
            assertEquals("Entered By", header.getCell(5).getStringCellValue());
            assertEquals("Confirmed By", header.getCell(6).getStringCellValue());
            assertEquals(who, book.getSheetAt(0).getRow(1).getCell(5).getStringCellValue());
            assertEquals(who, book.getSheetAt(0).getRow(1).getCell(6).getStringCellValue());
        }
        byte[] pdf = call(get(BASE + "/reports/collections/pdf"), t, "AUDITOR", null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        String text = new PdfTextExtractor(new PdfReader(pdf)).getTextFromPage(1);
        assertTrue(text.contains("Entered by") && text.contains("Confirmed by"), text);
    }
}
