package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.entity.ExpenseCategory;
import com.apartmentledger.accounting.repository.ExpenseCategoryRepository;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.config.rls.TestScopes;
import com.apartmentledger.config.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The Android app never sends a description, and the API marks it optional. */
@SpringBootTest
@AutoConfigureMockMvc
public class RecurringExpenseCreateIT extends com.apartmentledger.support.PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private SocietyRepository societyRepository;
    @Autowired private ExpenseCategoryRepository categoryRepository;

    @Test
    void recurringExpenseWithoutDescriptionIsSaved() throws Exception {
        String prefix = UUID.randomUUID().toString().replace("-", "").substring(0, 3).toUpperCase();
        Society society = TestScopes.asSystem(() -> societyRepository.save(Society.builder()
                .name("Society " + prefix).aptCodePrefix(prefix).lastAptCodeSeq(0L).lastTicketSeq(0)
                .addressStreet("1 St").addressCity("Hyderabad").addressState("TS").addressPin("500001")
                .lat(new BigDecimal("17.3850000")).lng(new BigDecimal("78.4867000"))
                .locationAccuracyM(10).flatCountApprox(1).status("ACTIVE").build()));
        ExpenseCategory category = new ExpenseCategory();
        category.setSocietyId(society.getId());
        category.setName("Security " + prefix);
        UUID categoryId = TestScopes.asSystem(() -> categoryRepository.save(category)).getId();
        String token = jwtService.generateAccessToken(
                UUID.randomUUID(), society.getId(), List.of("ADMIN"), "ADMIN", null);

        mockMvc.perform(post("/api/v1/admin/accounting/expenses/recurring")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryId":"%s","title":"Guard salary","amountPaise":1500000,
                                 "cronExpression":"0 0 0 5 * *"}""".formatted(categoryId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Guard salary"))
                .andExpect(jsonPath("$.description").value(nullValue()));
    }
}
