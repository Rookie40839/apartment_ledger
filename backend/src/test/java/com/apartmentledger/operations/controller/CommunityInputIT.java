package com.apartmentledger.operations.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** What people post is always a new row: an id in the request never reaches someone else's. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class CommunityInputIT extends PostgresRedisIT {

    private static final String BASE = "/api/v1/community";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;

    private String admin(Tenant t) {
        return jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("ADMIN"), "ADMIN", null);
    }

    private String resident(Tenant t) {
        return jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT", t.flat().getId());
    }

    private ResultActions send(String path, String token, String body) throws Exception {
        return mockMvc.perform(post(path).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String created(ResultActions r) throws Exception {
        return json.readTree(r.andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").asText();
    }

    private String text(String sql, String id) {
        return asSystem(() -> jdbc.queryForObject(sql, String.class, id));
    }

    @Test
    void anIdInTheRequestDoesNotOverwriteADiscussion() throws Exception {
        Tenant t = fixtures.tenant();
        String topic = created(send(BASE + "/discussions", admin(t), "{\"title\":\"Water\",\"body\":\"original\"}"));

        send(BASE + "/discussions", resident(t),
                "{\"id\":\"" + topic + "\",\"title\":\"Changed\",\"body\":\"changed\"}").andExpect(status().isOk());

        assertEquals("original", text("SELECT body FROM discussions WHERE id = ?::uuid", topic));
        assertEquals("ADMIN", text("SELECT author_type FROM discussions WHERE id = ?::uuid", topic));
    }

    @Test
    void anIdInTheRequestDoesNotOverwriteAReplyOfAnotherSociety() throws Exception {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        String topicA = created(send(BASE + "/discussions", admin(a), "{\"title\":\"A\",\"body\":\"a\"}"));
        String reply = created(send(BASE + "/discussions/" + topicA + "/replies", admin(a), "{\"body\":\"original\"}"));
        String topicB = created(send(BASE + "/discussions", resident(b), "{\"title\":\"B\",\"body\":\"b\"}"));

        send(BASE + "/discussions/" + topicB + "/replies", resident(b),
                "{\"id\":\"" + reply + "\",\"body\":\"changed\"}").andExpect(status().isOk());

        assertEquals("original", text("SELECT body FROM discussion_replies WHERE id = ?::uuid", reply));
        assertEquals(topicA, text("SELECT discussion_id::text FROM discussion_replies WHERE id = ?::uuid", reply));
    }

    @Test
    void aMeetingNeedsNoVenue_andTheLongestTitlesStillReachResidents() throws Exception {
        Tenant t = fixtures.tenant();
        String title = "x".repeat(200);
        send(BASE + "/admin/meetings", admin(t), "{\"title\":\"" + title + "\",\"scheduledAt\":\"2030-01-01T10:00:00Z\",\"venue\":null}")
                .andExpect(status().isOk());
        send(BASE + "/admin/notices", admin(t), "{\"title\":\"" + title + "\",\"body\":\"b\"}").andExpect(status().isOk());
        send(BASE + "/admin/polls", admin(t), "{\"title\":\"" + title + "\",\"options\":[\"a\",\"b\"]}").andExpect(status().isOk());

        assertEquals(3, asSystem(() -> jdbc.queryForObject("SELECT count(*)::int FROM notifications WHERE society_id = ? AND length(title) = 200",
                Integer.class, t.id())));
    }

    @Test
    void emptyPostsAreRefused() throws Exception {
        Tenant t = fixtures.tenant();
        send(BASE + "/discussions", resident(t), "{\"title\":\" \",\"body\":\"\"}").andExpect(status().isBadRequest());
        send(BASE + "/admin/notices", admin(t), "{\"title\":\"x\"}").andExpect(status().isBadRequest());
        send(BASE + "/admin/meetings", admin(t), "{\"title\":\"x\"}").andExpect(status().isBadRequest());
    }
}
