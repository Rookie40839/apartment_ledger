package com.apartmentledger.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/**
 * WB1: a request without a valid access token must get 401, the status both clients refresh on.
 * Before the fix Spring Security's default answered 403, so an expired token never triggered a
 * refresh and every page failed once the 15-minute token ran out. A signed-in caller without the
 * role still gets 403.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class UnauthenticatedStatusIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Value("${app.jwt.secret}") private String secret;

    @Test
    void anExpiredAccessTokenGets401() throws Exception {
        Tenant t = fixtures.tenant();
        JwtService expired = new JwtService(secret, -60_000, 60_000);
        String token = expired.generateAccessToken(t.admin().getId(), t.id(), List.of("ADMIN"), "ADMIN", null);
        mockMvc.perform(get("/api/v1/admin/accounting/bills").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void noTokenGets401() throws Exception {
        mockMvc.perform(get("/api/v1/admin/accounting/bills")).andExpect(status().isUnauthorized());
    }

    @Test
    void aSignedInCallerWithoutTheRoleStillGets403() throws Exception {
        Tenant t = fixtures.tenant();
        String token = jwtService.generateAccessToken(
                t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT", t.flat().getId());
        mockMvc.perform(get("/api/v1/admin/accounting/bills").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }
}
