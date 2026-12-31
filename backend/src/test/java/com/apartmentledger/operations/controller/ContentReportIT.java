package com.apartmentledger.operations.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.entity.Discussion;
import com.apartmentledger.operations.entity.DiscussionReply;
import com.apartmentledger.operations.repository.DiscussionReplyRepository;
import com.apartmentledger.operations.repository.DiscussionRepository;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Google Play's user-generated-content rule: people can report a post, and admins can act on it. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class ContentReportIT extends PostgresRedisIT {

    private static final String DISCUSSIONS = "/api/v1/community/discussions/";
    private static final String ADMIN_DISCUSSIONS = "/api/v1/community/admin/discussions/";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DiscussionRepository discussions;
    @Autowired private DiscussionReplyRepository replies;

    private Tenant t;
    private Discussion discussion;
    private DiscussionReply reply;

    @BeforeEach
    void setUp() {
        t = fixtures.tenant();
        asSystem(() -> {
            discussion = discussions.save(Discussion.builder().societyId(t.id()).title("Lift").body("The lift is slow")
                    .authorId(t.resident().getId()).authorType("RESIDENT").build());
            reply = replies.save(DiscussionReply.builder().discussionId(discussion.getId()).body("Rude words")
                    .authorId(t.resident().getId()).authorType("RESIDENT").build());
            return null;
        });
    }

    @Test
    void aReportTellsTheAdminsWhoWroteWhatAndWhy_oncePerPersonPerDay() throws Exception {
        String body = "{\"replyId\":\"" + reply.getId() + "\",\"reason\":\"Abusive\"}";
        report(resident(t), body).andExpect(status().isNoContent());
        report(resident(t), body).andExpect(status().isNoContent());

        List<String> sent = reportsTo(t);
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0)).contains("Rude words", "Abusive", t.resident().getFullName());
    }

    @Test
    void theDiscussionItselfCanBeReported_butOnlyWithAReason() throws Exception {
        report(resident(t), "{\"reason\":\" \"}").andExpect(status().isBadRequest());
        report(resident(t), "{\"reason\":\"Spam\"}").andExpect(status().isNoContent());
        assertThat(reportsTo(t)).singleElement().asString().contains("The lift is slow", "Spam");
    }

    @Test
    void anotherSocietyCanNeitherReportNorRemove() throws Exception {
        Tenant other = fixtures.tenant();
        report(resident(other), "{\"reason\":\"Spam\"}").andExpect(status().isNotFound());
        remove(admin(other)).andExpect(status().isNotFound());
        assertThat(reportsTo(t)).isEmpty();
    }

    @Test
    void onlyAnAdminRemovesAReply_andThenNobodySeesIt() throws Exception {
        remove(resident(t)).andExpect(status().isForbidden());
        remove(admin(t)).andExpect(status().isNoContent());
        mockMvc.perform(get(DISCUSSIONS + discussion.getId() + "/replies").header("Authorization", resident(t)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        remove(admin(t)).andExpect(status().isNotFound());
    }

    private ResultActions report(String auth, String body) throws Exception {
        return mockMvc.perform(post(DISCUSSIONS + discussion.getId() + "/report").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions remove(String auth) throws Exception {
        return mockMvc.perform(delete(ADMIN_DISCUSSIONS + discussion.getId() + "/replies/" + reply.getId())
                .header("Authorization", auth));
    }

    private List<String> reportsTo(Tenant tenant) {
        return asSystem(() -> jdbc.queryForList(
                "SELECT body FROM notifications WHERE type = 'CONTENT_REPORT' AND user_id = ?", String.class, tenant.admin().getId()));
    }

    private String resident(Tenant x) {
        return "Bearer " + jwtService.generateAccessToken(x.resident().getId(), x.id(), List.of("RESIDENT"), "RESIDENT", x.flat().getId());
    }

    private String admin(Tenant x) {
        return "Bearer " + jwtService.generateAccessToken(x.admin().getId(), x.id(), List.of("ADMIN"), "ADMIN", null);
    }
}
