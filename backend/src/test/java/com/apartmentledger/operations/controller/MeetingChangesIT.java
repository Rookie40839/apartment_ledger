package com.apartmentledger.operations.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.entity.Meeting;
import com.apartmentledger.operations.repository.MeetingRepository;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Scheduling, moving and cancelling meetings, a resident's own reply, and discussions that were removed. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class MeetingChangesIT extends PostgresRedisIT {

    private static final String BASE = "/api/v1/community";
    private static final String MEETINGS = BASE + "/admin/meetings";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private MeetingRepository meetings;

    private Tenant t;
    private String admin;
    private String resident;

    @BeforeEach
    void setUp() {
        t = fixtures.tenant();
        admin = jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("ADMIN"), "ADMIN", null);
        resident = jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT", t.flat().getId());
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token, String body) throws Exception {
        return mockMvc.perform(request.header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String meeting(String title, String at) {
        return "{\"title\":\"" + title + "\",\"scheduledAt\":\"" + at + "\",\"venue\":\"Hall\"}";
    }

    private String id(ResultActions r) throws Exception {
        return json.readTree(r.andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").asText();
    }

    private String notificationBody(String type) {
        return asSystem(() -> jdbc.queryForObject("SELECT body FROM notifications WHERE society_id = ? AND type = ?",
                String.class, t.id(), type));
    }

    @Test
    void aMeetingIsScheduledInTheFuture_andAnnouncedInIndianTime() throws Exception {
        call(post(MEETINGS), admin, meeting("AGM", "2001-01-01T10:00:00Z")).andExpect(status().isBadRequest());
        call(post(MEETINGS), admin, meeting("AGM", "2090-01-01T12:30:00Z")).andExpect(status().isOk());
        assertEquals("Scheduled for: Sun 1 Jan 2090, 6:00 PM", notificationBody("NEW_MEETING"));
    }

    @Test
    void movingAMeetingClearsTheRepliesAndTellsResidents() throws Exception {
        String id = id(call(post(MEETINGS), admin, meeting("AGM", "2090-01-01T12:30:00Z")));
        call(post(BASE + "/resident/meetings/" + id + "/rsvp"), resident, "{\"response\":\"MAYBE\"}").andExpect(status().isOk());
        call(get(BASE + "/meetings"), resident, "").andExpect(jsonPath("$[0].myRsvp").value("MAYBE"));

        // Same time: the reply still holds.
        call(put(MEETINGS + "/" + id), admin, meeting("Annual meeting", "2090-01-01T12:30:00Z")).andExpect(status().isOk());
        call(get(BASE + "/meetings"), resident, "").andExpect(jsonPath("$[0].title").value("Annual meeting"))
                .andExpect(jsonPath("$[0].myRsvp").value("MAYBE"));

        asSystem(() -> jdbc.update("DELETE FROM notifications WHERE society_id = ?", t.id()));
        call(put(MEETINGS + "/" + id), admin, meeting("Annual meeting", "2090-01-02T12:30:00Z")).andExpect(status().isOk());
        call(get(BASE + "/meetings"), resident, "").andExpect(jsonPath("$[0].myRsvp").isEmpty());
        assertEquals("Now on Mon 2 Jan 2090, 6:00 PM. Please reply again.", notificationBody("MEETING_UPDATED"));

        call(put(MEETINGS + "/" + id), admin, meeting("AGM", "2001-01-01T10:00:00Z")).andExpect(status().isBadRequest());
    }

    @Test
    void aCancelledMeetingIsGoneAndResidentsAreTold() throws Exception {
        String id = id(call(post(MEETINGS), admin, meeting("AGM", "2090-01-01T12:30:00Z")));
        call(post(BASE + "/resident/meetings/" + id + "/rsvp"), resident, "{\"response\":\"ATTENDING\"}").andExpect(status().isOk());

        call(delete(MEETINGS + "/" + id), resident, "").andExpect(status().isForbidden());
        call(delete(MEETINGS + "/" + id), admin, "").andExpect(status().isNoContent());

        call(get(BASE + "/meetings"), resident, "").andExpect(jsonPath("$").isEmpty());
        assertEquals("It was planned for Sun 1 Jan 2090, 6:00 PM.", notificationBody("MEETING_CANCELLED"));
    }

    @Test
    void aMeetingThatTookPlaceOrBelongsToAnotherSocietyCannotBeChanged() throws Exception {
        Meeting past = asSystem(() -> meetings.save(Meeting.builder().societyId(t.id()).title("Held")
                .scheduledAt(AppTime.now().minusDays(1).toOffsetDateTime()).scheduledBy(t.admin().getId()).build()));
        call(put(MEETINGS + "/" + past.getId()), admin, meeting("x", "2090-01-01T10:00:00Z")).andExpect(status().isConflict());
        call(delete(MEETINGS + "/" + past.getId()), admin, "").andExpect(status().isConflict());

        String mine = id(call(post(MEETINGS), admin, meeting("AGM", "2090-01-01T12:30:00Z")));
        Tenant other = fixtures.tenant();
        String stranger = jwtService.generateAccessToken(other.admin().getId(), other.id(), List.of("ADMIN"), "ADMIN", null);
        call(put(MEETINGS + "/" + mine), stranger, meeting("x", "2090-01-01T10:00:00Z")).andExpect(status().isNotFound());
        call(delete(MEETINGS + "/" + mine), stranger, "").andExpect(status().isNotFound());
    }

    @Test
    void aRemovedDiscussionTakesNoRepliesAndCannotBePinnedOrClosed() throws Exception {
        String id = id(call(post(BASE + "/discussions"), resident, "{\"title\":\"Water\",\"body\":\"x\"}"));
        String asAdmin = BASE + "/admin/discussions/" + id;
        call(delete(asAdmin), admin, "").andExpect(status().isNoContent());

        call(post(BASE + "/discussions/" + id + "/replies"), resident, "{\"body\":\"late\"}").andExpect(status().isNotFound());
        call(post(asAdmin + "/pin"), admin, "").andExpect(status().isNotFound());
        call(post(asAdmin + "/close"), admin, "").andExpect(status().isNotFound());
    }

    @Test
    void theWrongMethodOrContentTypeIsAClientErrorNotAServerError() throws Exception {
        call(delete(BASE + "/discussions"), admin, "").andExpect(status().isMethodNotAllowed());
        mockMvc.perform(post(BASE + "/discussions").header("Authorization", "Bearer " + admin)
                .contentType(MediaType.TEXT_PLAIN).content("hello")).andExpect(status().isUnsupportedMediaType());
    }
}
