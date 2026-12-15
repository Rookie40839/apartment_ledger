package com.apartmentledger.accounting.controller;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.service.RazorpayService;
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
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** B1: with the default settings Razorpay is off: no beans, no order endpoint, no public webhook. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class RazorpayOffIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private ApplicationContext context;

    @Test
    void createOrderIsNotFound() throws Exception {
        Tenant t = fixtures.tenant();
        Bill bill = fixtures.bill(t, 300_000L, LocalDate.of(2026, 3, 1));
        String token = jwtService.generateAccessToken(
                t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT", t.flat().getId());
        mockMvc.perform(post("/api/v1/resident/accounting/payments/create-order")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billId\":\"" + bill.getId() + "\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void theWebhookIsNotPublic() throws Exception {
        for (String url : List.of("/api/v1/webhooks/razorpay", "/api/webhooks/razorpay")) {
            mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void theWebhookIsNotFoundEvenWhenSignedIn() throws Exception {
        Tenant t = fixtures.tenant();
        String token = jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("ADMIN"), "ADMIN", null);
        mockMvc.perform(post("/api/v1/webhooks/razorpay").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void noRazorpayBeansExist() {
        assertTrue(context.getBeansOfType(RazorpayService.class).isEmpty());
        assertTrue(context.getBeansOfType(RazorpayWebhookController.class).isEmpty());
    }
}
