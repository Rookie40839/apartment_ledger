package com.apartmentledger.operations.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/**
 * FX5: discussion_replies has no society_id, so row-level security cannot hide another society's
 * replies. The endpoint must load the discussion with the caller's society first.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class DiscussionRepliesIsolationIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private DiscussionRepository discussionRepository;
    @Autowired private DiscussionReplyRepository replyRepository;

    @Test
    void aResidentOfAnotherSocietyGets404ForTheReplies() throws Exception {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        Discussion discussion = discussionWithReply(b);

        mockMvc.perform(get("/api/v1/community/discussions/" + discussion.getId() + "/replies")
                        .header("Authorization", "Bearer " + residentToken(a)))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/community/discussions/" + discussion.getId() + "/replies")
                        .header("Authorization", "Bearer " + residentToken(b)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void anAdminOfAnotherSocietyGets404Too() throws Exception {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        Discussion discussion = discussionWithReply(b);
        String adminA = jwtService.generateAccessToken(a.admin().getId(), a.id(), List.of("ADMIN"), "ADMIN", null);

        mockMvc.perform(get("/api/v1/community/discussions/" + discussion.getId() + "/replies")
                        .header("Authorization", "Bearer " + adminA))
                .andExpect(status().isNotFound());
    }

    private String residentToken(Tenant t) {
        return jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT",
                t.flat().getId());
    }

    private Discussion discussionWithReply(Tenant t) {
        return asSystem(() -> {
            Discussion d = discussionRepository.save(Discussion.builder()
                    .societyId(t.id()).title("Lift").body("The lift is slow")
                    .authorId(t.resident().getId()).authorType("RESIDENT").build());
            DiscussionReply reply = new DiscussionReply();
            reply.setDiscussionId(d.getId());
            reply.setAuthorId(t.resident().getId());
            reply.setAuthorType("RESIDENT");
            reply.setBody("Agreed, private to this society");
            replyRepository.save(reply);
            return d;
        });
    }
}
