package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.service.LedgerService;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.config.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
public class BillingRollbackIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SocietyRepository societyRepository;

    @Autowired
    private FlatRepository flatRepository;

    @Autowired
    private BillRepository billRepository;

    @Autowired
    private JwtService jwtService;

    @MockBean
    private LedgerService ledgerService;

    @Test
    void generateBills_whenLedgerFails_returns5xxAndRollsBackBills() throws Exception {
        Society society = Society.builder()
                .name("Rollback Test Society " + UUID.randomUUID())
                .aptCodePrefix(UUID.randomUUID().toString().replace("-", "").substring(0, 3).toUpperCase())
                .lastAptCodeSeq(0L)
                .lastTicketSeq(0)
                .addressStreet("1 Test St")
                .addressCity("Bengaluru")
                .addressState("KA")
                .addressPin("560001")
                .lat(new BigDecimal("12.9716000"))
                .lng(new BigDecimal("77.5946000"))
                .locationAccuracyM(10)
                .flatCountApprox(1)
                .status("ACTIVE")
                .build();
        society = societyRepository.save(society);

        Flat flat = Flat.builder()
                .societyId(society.getId())
                .flatNumber("R-101")
                .block("R")
                .floor(1)
                .status("OCCUPIED")
                .build();
        flatRepository.save(flat);

        when(ledgerService.recordEntry(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new DataIntegrityViolationException("Simulated le_account_type_check failure"));

        String adminToken = jwtService.generateAccessToken(
                UUID.randomUUID(),
                society.getId(),
                List.of("ADMIN"),
                "ADMIN",
                null
        );

        LocalDate testMonth = LocalDate.of(2099, 12, 1);

        mockMvc.perform(post("/api/v1/admin/accounting/bills/generate")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"societyId\":\"" + society.getId()
                                + "\",\"billingMonth\":\"" + testMonth
                                + "\",\"description\":\"Rollback test\"}"))
                .andExpect(status().is5xxServerError());

        List<Bill> persisted = billRepository.findBySocietyIdOrderByBillingMonthDesc(society.getId());
        assertEquals(0, persisted.size(), "Expected zero bills persisted after ledger failure");
    }
}
