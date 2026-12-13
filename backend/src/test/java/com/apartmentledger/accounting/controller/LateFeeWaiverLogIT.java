package com.apartmentledger.accounting.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** DS4 (ADM-10): GET /admin/accounting/late-fee-waivers lists this society's waivers only. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class LateFeeWaiverLogIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbc;

    private String token(Tenant t, String role) {
        return "Bearer " + jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of(role), "ADMIN", null);
    }

    private Bill billWithLateFee(Tenant t) {
        Bill bill = fixtures.bill(t, 100000, LocalDate.of(2026, 10, 1));
        asSystem(() -> jdbc.update("UPDATE bills SET late_fee_paise = 5000, total_paise = 105000 WHERE id = ?", bill.getId()));
        return bill;
    }

    @Test
    void waiverShowsInTheLogForAdminsAndAuditorsButNotAnotherSociety() throws Exception {
        Tenant mine = fixtures.tenant();
        Tenant other = fixtures.tenant();
        Bill bill = billWithLateFee(mine);
        Bill otherBill = billWithLateFee(other);

        mockMvc.perform(post("/api/v1/admin/accounting/bills/" + bill.getId() + "/waive-late-fee")
                        .param("reason", "first time").header("Authorization", token(mine, "ADMIN")))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/admin/accounting/bills/" + otherBill.getId() + "/waive-late-fee")
                        .param("reason", "other society").header("Authorization", token(other, "ADMIN")))
                .andExpect(status().isOk());

        for (String role : List.of("ADMIN", "AUDITOR")) {
            mockMvc.perform(get("/api/v1/admin/accounting/late-fee-waivers").header("Authorization", token(mine, role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].billId").value(bill.getId().toString()))
                    .andExpect(jsonPath("$[0].waivedAmountPaise").value(5000))
                    .andExpect(jsonPath("$[0].reason").value("first time"))
                    .andExpect(jsonPath("$[0].waivedBy").value(mine.admin().getId().toString()));
        }
    }

    @Test
    void residentsCannotReadTheLog() throws Exception {
        Tenant t = fixtures.tenant();
        String token = "Bearer " + jwtService.generateAccessToken(
                t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT", t.flat().getId());
        mockMvc.perform(get("/api/v1/admin/accounting/late-fee-waivers").header("Authorization", token))
                .andExpect(status().isForbidden());
    }

    @Test
    void emptyForANewSociety() throws Exception {
        Tenant t = fixtures.tenant();
        mockMvc.perform(get("/api/v1/admin/accounting/late-fee-waivers").header("Authorization", token(t, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }
}
