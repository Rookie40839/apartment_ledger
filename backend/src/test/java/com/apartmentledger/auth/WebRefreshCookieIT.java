package com.apartmentledger.auth;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** WB1: the web refresh token lives in an HttpOnly cookie; Android's body flow is unchanged. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class WebRefreshCookieIT extends PostgresRedisIT {

    private static final String ALLOWED_ORIGIN = "http://localhost:5173"; // in the default CORS_ORIGINS

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private AdminRepository adminRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper json;

    private String adminEmail() {
        Tenant t = fixtures.tenant();
        String email = "web_" + UUID.randomUUID().toString().substring(0, 8) + "@x.com";
        asSystem(() -> {
            Admin admin = adminRepository.findById(t.admin().getId()).orElseThrow();
            admin.setEmail(email);
            admin.setPasswordHash(passwordEncoder.encode("Password123"));
            adminRepository.save(admin);
        });
        return email;
    }

    private MockHttpServletResponse login(String email, boolean web) throws Exception {
        MockHttpServletRequestBuilder req = post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"Password123\"}");
        if (web) req = req.header("X-Client", "web");
        MockHttpServletResponse res = mockMvc.perform(req).andReturn().getResponse();
        assertEquals(200, res.getStatus());
        return res;
    }

    private static String cookieValue(MockHttpServletResponse res) {
        String header = res.getHeader(HttpHeaders.SET_COOKIE);
        assertNotNull(header, "Set-Cookie expected");
        return header.substring(header.indexOf('=') + 1, header.indexOf(';'));
    }

    /** What the web client sends for a cookie call: an empty JSON object. */
    private static MockHttpServletRequestBuilder webPost(String url) {
        return post(url).contentType(MediaType.APPLICATION_JSON).content("{}");
    }

    private JsonNode body(MockHttpServletResponse res) throws Exception {
        return json.readTree(res.getContentAsString());
    }

    @Test
    void webLoginSetsAnHttpOnlyStrictCookieAndKeepsTheTokenOutOfTheBody() throws Exception {
        MockHttpServletResponse res = login(adminEmail(), true);
        String header = res.getHeader(HttpHeaders.SET_COOKIE);
        assertNotNull(header);
        assertTrue(header.startsWith("al_refresh="), header);
        assertTrue(header.contains("HttpOnly"), header);
        assertTrue(header.contains("Secure"), header);
        assertTrue(header.contains("SameSite=Strict"), header);
        assertTrue(header.contains("Path=/api/v1/auth"), header);
        assertTrue(body(res).get("refreshToken").isNull(), "web body must not carry the refresh token");
        assertFalse(body(res).get("accessToken").asText().isBlank());
    }

    @Test
    void androidLoginGetsNoCookieAndTheBodyFlowStillWorks() throws Exception {
        MockHttpServletResponse res = login(adminEmail(), false);
        assertNull(res.getHeader(HttpHeaders.SET_COOKIE));
        String refresh = body(res).get("refreshToken").asText();
        assertFalse(refresh.isBlank());

        MockHttpServletResponse again = mockMvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + refresh + "\"}")).andReturn().getResponse();
        assertEquals(200, again.getStatus());
        assertNull(again.getHeader(HttpHeaders.SET_COOKIE));
        assertFalse(body(again).get("refreshToken").asText().isBlank());
    }

    @Test
    void refreshThroughTheCookieRotatesIt() throws Exception {
        String first = cookieValue(login(adminEmail(), true));

        MockHttpServletResponse res = mockMvc.perform(webPost("/api/v1/auth/refresh")
                .header("X-Client", "web").header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                .cookie(new Cookie("al_refresh", first))).andReturn().getResponse();
        assertEquals(200, res.getStatus());
        assertFalse(body(res).get("accessToken").asText().isBlank());
        assertTrue(body(res).get("refreshToken").isNull());
        String second = cookieValue(res);
        assertFalse(second.equals(first), "the cookie is rotated");

        // The old cookie was revoked by the rotation.
        int reuse = mockMvc.perform(webPost("/api/v1/auth/refresh").header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                .cookie(new Cookie("al_refresh", first))).andReturn().getResponse().getStatus();
        assertEquals(401, reuse);
    }

    @Test
    void cookieRefreshFromAnotherOriginOrWithoutOneIsForbidden() throws Exception {
        String cookie = cookieValue(login(adminEmail(), true));

        int wrong = mockMvc.perform(webPost("/api/v1/auth/refresh").header("X-Client", "web")
                .header(HttpHeaders.ORIGIN, "https://evil.example").cookie(new Cookie("al_refresh", cookie)))
                .andReturn().getResponse().getStatus();
        assertEquals(403, wrong);

        int missing = mockMvc.perform(webPost("/api/v1/auth/refresh").header("X-Client", "web")
                .cookie(new Cookie("al_refresh", cookie))).andReturn().getResponse().getStatus();
        assertEquals(403, missing);

        // Neither attempt used up the token: the right origin still works.
        int ok = mockMvc.perform(webPost("/api/v1/auth/refresh").header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                .cookie(new Cookie("al_refresh", cookie))).andReturn().getResponse().getStatus();
        assertEquals(200, ok);
    }

    @Test
    void noBodyAndNoCookieIsABadRequest() throws Exception {
        int status = mockMvc.perform(webPost("/api/v1/auth/refresh").header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN))
                .andReturn().getResponse().getStatus();
        assertEquals(400, status);
    }

    @Test
    void logoutReadsTheCookieRevokesItAndClearsIt() throws Exception {
        MockHttpServletResponse in = login(adminEmail(), true);
        String cookie = cookieValue(in);
        String access = body(in).get("accessToken").asText();

        // Logout needs the access token (it always did); the refresh token comes from the cookie.
        MockHttpServletResponse out = mockMvc.perform(webPost("/api/v1/auth/logout").header("X-Client", "web")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + access)
                .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN).cookie(new Cookie("al_refresh", cookie)))
                .andReturn().getResponse();
        assertEquals(200, out.getStatus());
        assertTrue(out.getHeader(HttpHeaders.SET_COOKIE).contains("Max-Age=0"));

        int after = mockMvc.perform(webPost("/api/v1/auth/refresh").header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                .cookie(new Cookie("al_refresh", cookie))).andReturn().getResponse().getStatus();
        assertEquals(401, after);
    }
}
