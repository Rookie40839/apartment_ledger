package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.entity.ExpenseCategory;
import com.apartmentledger.accounting.repository.ExpenseCategoryRepository;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.config.rls.TestScopes;
import com.apartmentledger.config.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The Android app never sends a description, and the API marks it optional. */
@SpringBootTest
@AutoConfigureMockMvc
@org.springframework.context.annotation.Import(com.apartmentledger.support.ItFixtures.class)
public class RecurringExpenseCreateIT extends com.apartmentledger.support.PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private com.apartmentledger.support.ItFixtures fixtures;
    @Autowired private ExpenseCategoryRepository categoryRepository;

    @Test
    void recurringExpenseWithoutDescriptionIsSaved() throws Exception {
        var t = fixtures.tenant();
        Society society = t.society();
        ExpenseCategory category = new ExpenseCategory();
        category.setSocietyId(society.getId());
        category.setName("Security");
        UUID categoryId = TestScopes.asSystem(() -> categoryRepository.save(category)).getId();
        String token = jwtService.generateAccessToken(
                t.admin().getId(), society.getId(), List.of("ADMIN"), "ADMIN", null);

        mockMvc.perform(post("/api/v1/admin/accounting/expenses/recurring")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryId":"%s","title":"Guard salary","amountPaise":1500000,
                                 "cronExpression":"0 0 0 5 * *"}""".formatted(categoryId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Guard salary"))
                .andExpect(jsonPath("$.description").value(nullValue()))
                .andExpect(jsonPath("$.createdBy").value(t.admin().getId().toString()));
    }

    private String category(com.apartmentledger.support.ItFixtures.Tenant t) {
        ExpenseCategory category = new ExpenseCategory();
        category.setSocietyId(t.id());
        category.setName("Security");
        return TestScopes.asSystem(() -> categoryRepository.save(category)).getId().toString();
    }

    private org.springframework.test.web.servlet.ResultActions as(com.apartmentledger.support.ItFixtures.Tenant t, String role,
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).header("Authorization", "Bearer "
                + jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of(role), "ADMIN", null)));
    }

    @Test
    void whatCouldNeverBePostedIsRefused() throws Exception {
        var t = fixtures.tenant();
        String own = category(t);
        String good = "0 0 0 5 * *";
        String body = "{\"categoryId\":\"%s\",\"title\":\"%s\",\"amountPaise\":%s,\"cronExpression\":\"%s\"}";
        for (String bad : List.of(
                body.formatted(own, "Guard", "-100", good),
                body.formatted(own, "Guard", "0", good),
                body.formatted(own, "Guard", "null", good),
                body.formatted(own, " ", "100", good),
                body.formatted(own, "x".repeat(101), "100", good),
                body.formatted(own, "Guard", "100", "every month"),
                body.formatted(own, "Guard", "100", "0 0 0 31 2 *"),
                body.formatted(category(fixtures.tenant()), "Guard", "100", good))) {
            as(t, "ADMIN", post("/api/v1/admin/accounting/expenses/recurring").content(bad)).andExpect(status().isBadRequest());
        }
        as(t, "ADMIN", post("/api/v1/admin/accounting/expenses/recurring").content(body.formatted(own, "Guard", "100", good)))
                .andExpect(status().isOk());
    }

    @Test
    void aStoppedOneIsGoneFromTheList_andOnlyItsOwnSocietyCanStopIt() throws Exception {
        var t = fixtures.tenant();
        String list = "/api/v1/admin/accounting/expenses/recurring";
        String created = as(t, "ADMIN", post(list).content("""
                {"categoryId":"%s","title":"Guard","amountPaise":100,"cronExpression":"0 0 0 5 * *"}""".formatted(category(t))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String one = list + "/" + com.jayway.jsonpath.JsonPath.read(created, "$.id");

        as(fixtures.tenant(), "ADMIN", delete(one)).andExpect(status().isNotFound());
        as(t, "AUDITOR", delete(one)).andExpect(status().isForbidden());
        as(t, "ACCOUNTANT", get(list)).andExpect(jsonPath("$.length()").value(1));
        as(t, "ACCOUNTANT", delete(one)).andExpect(status().isOk());
        as(t, "ACCOUNTANT", get(list)).andExpect(jsonPath("$.length()").value(0));
    }
}
