package com.apartmentledger.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** FT6: GET /auth/me returns the caller's own details, from the token's user and society only. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class AuthMeIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;

    @Test
    void aResidentSeesTheirOwnDetailsAndFlat() throws Exception {
        Tenant t = fixtures.tenant();
        String token = jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT",
                t.flat().getId());
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(t.resident().getId().toString()))
                .andExpect(jsonPath("$.role").value("RESIDENT"))
                .andExpect(jsonPath("$.email").value(t.resident().getEmail()))
                .andExpect(jsonPath("$.mobile").value(t.resident().getMobile()))
                .andExpect(jsonPath("$.aptCode").value(t.resident().getAptCode()))
                .andExpect(jsonPath("$.flatLabel").value("A-101"))
                .andExpect(jsonPath("$.societyName").value(t.society().getName()))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void anAdminSeesTheirRoleAndNoFlat() throws Exception {
        Tenant t = fixtures.tenant();
        String token = jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("ADMIN"), "ADMIN", null);
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.fullName").value(t.admin().getFullName()))
                .andExpect(jsonPath("$.aptCode").doesNotExist())
                .andExpect(jsonPath("$.flatLabel").doesNotExist());
    }

    @Test
    void aTokenWhoseUserIsNotInItsSocietyIs404_andNoTokenIsRefused() throws Exception {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        String forged = jwtService.generateAccessToken(a.admin().getId(), b.id(), List.of("ADMIN"), "ADMIN", null);
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + forged)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/auth/me")).andExpect(status().is4xxClientError());
    }
}
