package com.apartmentledger.operations.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.entity.ComplaintCategory;
import com.apartmentledger.operations.repository.ComplaintCategoryRepository;
import com.apartmentledger.operations.service.SesEmailService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** FX7: per-society ticket numbers, and status changes reach the resident by email. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class HelpdeskRulesIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ComplaintCategoryRepository categoryRepository;
    @Autowired private SocietyRepository societyRepository;
    @MockBean private SesEmailService sesEmailService;

    @Test
    void complaintsInOneSocietyGetConsecutiveTicketNumbers_andEachSocietyStartsAtOne() throws Exception {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        int year = AppTime.today().getYear();

        assertEquals("TKT-" + year + "-0001", file(a).get("ticketId").asText());
        assertEquals("TKT-" + year + "-0002", file(a).get("ticketId").asText());
        assertEquals("TKT-" + year + "-0001", file(b).get("ticketId").asText(), "the sequence is per society");
        assertEquals(2, (int) asSystem(() -> societyRepository.findById(a.id()).orElseThrow().getLastTicketSeq()));
    }

    @Test
    void aStatusChangeEmailsTheResident() throws Exception {
        Tenant t = fixtures.tenant();
        JsonNode complaint = file(t);
        String adminToken = jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("ADMIN"), "ADMIN", null);

        mockMvc.perform(post("/api/v1/admin/helpdesk/complaints/" + complaint.get("id").asText() + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\",\"note\":\"plumber booked\"}"))
                .andExpect(status().isOk());

        verify(sesEmailService, timeout(5000)).sendEmail(eq(t.resident().getEmail()),
                contains(complaint.get("ticketId").asText()), anyString());
    }

    private JsonNode file(Tenant t) throws Exception {
        UUID categoryId = asSystem(() -> categoryRepository.save(ComplaintCategory.builder()
                .societyId(t.id()).name("Plumbing " + UUID.randomUUID()).isDefault(false).build())).getId();
        String token = jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT",
                t.flat().getId());
        String body = mockMvc.perform(post("/api/v1/resident/helpdesk/complaints")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":\"" + categoryId + "\",\"title\":\"Leak\",\"description\":\"Water\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }
}
