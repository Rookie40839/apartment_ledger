package com.apartmentledger.config.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** A refresh token lives for days and is revoked only in the database, so it must never sign anyone in. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class TokenTypeIT extends PostgresRedisIT {

    private static final String BILLS = "/api/v1/resident/accounting/bills/flat";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;

    @Test
    void onlyAnAccessTokenSignsIn() throws Exception {
        Tenant t = fixtures.tenant();
        String access = jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT", t.flat().getId());
        String refresh = jwtService.generateRefreshToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT", t.flat().getId());

        mockMvc.perform(get(BILLS).header("Authorization", "Bearer " + access)).andExpect(status().isOk());
        mockMvc.perform(get(BILLS).header("Authorization", "Bearer " + refresh)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BILLS).header("Authorization", "Bearer ")).andExpect(status().isUnauthorized());
    }
}
