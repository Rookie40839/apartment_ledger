package com.apartmentledger.operations.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.entity.Discussion;
import com.apartmentledger.operations.entity.Meeting;
import com.apartmentledger.operations.entity.Notice;
import com.apartmentledger.operations.repository.DiscussionRepository;
import com.apartmentledger.operations.repository.MeetingRepository;
import com.apartmentledger.operations.repository.NoticeRepository;
import com.apartmentledger.operations.service.CommunityScheduler;
import com.apartmentledger.operations.service.S3StorageService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** FT3: notice expiry, meeting minutes, removing discussions and polls, complaint categories, audit filters. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class CommunityOpsGapsIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private NoticeRepository noticeRepository;
    @Autowired private MeetingRepository meetingRepository;
    @Autowired private DiscussionRepository discussionRepository;
    @Autowired private CommunityScheduler communityScheduler;
    @MockBean private S3StorageService s3StorageService;

    private String admin(Tenant t) {
        return "Bearer " + jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("ADMIN"), "ADMIN", null);
    }

    private String staff(Tenant t, String role) {
        return "Bearer " + jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of(role), "ADMIN", null);
    }

    private String resident(Tenant t) {
        return "Bearer " + jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT",
                t.flat().getId());
    }

    private MvcResult call(MockHttpServletRequestBuilder req, String auth, String json, int expected) throws Exception {
        if (json != null) req = req.contentType(MediaType.APPLICATION_JSON).content(json);
        return mockMvc.perform(req.header("Authorization", auth)).andExpect(status().is(expected)).andReturn();
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private static List<String> field(JsonNode array, String name) {
        List<String> out = new ArrayList<>();
        array.forEach(n -> out.add(n.get(name).asText()));
        return out;
    }

    // ---- NB-003 ----

    @Test
    void expiredNoticesAreHiddenAtOnce_andArchivedByTheNightlyJob() throws Exception {
        Tenant t = fixtures.tenant();
        LocalDate today = AppTime.today();
        Notice expired = notice(t, "Water cut on Sunday", today.minusDays(1));
        Notice lastDay = notice(t, "AGM today", today);
        Notice open = notice(t, "Gym rules", null);

        List<String> titles = field(json(call(get("/api/v1/community/notices"), resident(t), null, 200)), "title");
        assertEquals(List.of("Gym rules", "AGM today"), titles, "the expired notice is hidden; the expiry day still shows");

        communityScheduler.archiveExpiredNotices();

        assertTrue(asSystem(() -> noticeRepository.findById(expired.getId()).orElseThrow()).isArchived());
        assertFalse(asSystem(() -> noticeRepository.findById(lastDay.getId()).orElseThrow()).isArchived());
        assertFalse(asSystem(() -> noticeRepository.findById(open.getId()).orElseThrow()).isArchived());
    }

    // ---- MT-003 / MT-004 ----

    @Test
    void anAdminUploadsMinutes_andAnyMemberCanReadThem() throws Exception {
        Tenant t = fixtures.tenant();
        Meeting past = meeting(t, "Annual general meeting", "Budget and lift repair", -10);
        meeting(t, "Garden committee", "Plants", -5);
        when(s3StorageService.generateUploadPresignedUrl(anyString(), eq("application/pdf"))).thenReturn("https://s3/put");
        when(s3StorageService.generateDownloadPresignedUrl(startsWith("societies/" + t.id() + "/meetings/" + past.getId())))
                .thenReturn("https://s3/get");
        String base = "/api/v1/community/admin/meetings/" + past.getId();

        call(post(base + "/minutes-upload-url"), admin(t), "{\"contentType\":\"image/png\",\"sizeBytes\":1000}", 400);
        call(post(base + "/minutes-upload-url"), admin(t), "{\"contentType\":\"application/pdf\",\"sizeBytes\":10485761}", 400);
        JsonNode upload = json(call(post(base + "/minutes-upload-url"), admin(t),
                "{\"contentType\":\"application/pdf\",\"sizeBytes\":10485760}", 200));
        assertEquals("https://s3/put", upload.get("url").asText());
        String key = upload.get("s3Key").asText();

        call(post(base + "/minutes"), admin(t), "{\"s3Key\":\"societies/" + UUID.randomUUID() + "/x.pdf\"}", 400);
        call(get("/api/v1/community/meetings/" + past.getId() + "/minutes-url"), resident(t), null, 404);
        call(post(base + "/minutes"), admin(t), "{\"s3Key\":\"" + key + "\"}", 200);

        assertEquals("https://s3/get", json(call(get("/api/v1/community/meetings/" + past.getId() + "/minutes-url"),
                resident(t), null, 200)).get("url").asText());

        JsonNode list = json(call(get("/api/v1/community/meetings?q=LIFT"), resident(t), null, 200));
        assertEquals(1, list.size(), "q matches the agenda, ignoring case");
        assertTrue(list.get(0).get("hasMinutes").asBoolean());
        assertFalse(list.get(0).has("minutesS3Key"), "the S3 key itself is not exposed");
        assertEquals(2, json(call(get("/api/v1/community/meetings"), resident(t), null, 200)).size());
    }

    @Test
    void minutesRoutesAre404ForAnotherSocietysMeeting_andResidentsCannotUpload() throws Exception {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        Meeting theirs = meeting(b, "AGM", null, -1);
        call(post("/api/v1/community/admin/meetings/" + theirs.getId() + "/minutes-upload-url"), admin(a),
                "{\"contentType\":\"application/pdf\",\"sizeBytes\":100}", 404);
        call(post("/api/v1/community/admin/meetings/" + theirs.getId() + "/minutes"), admin(a),
                "{\"s3Key\":\"societies/" + b.id() + "/meetings/" + theirs.getId() + "/minutes/x.pdf\"}", 404);
        call(get("/api/v1/community/meetings/" + theirs.getId() + "/minutes-url"), resident(a), null, 404);
        call(post("/api/v1/community/admin/meetings/" + theirs.getId() + "/minutes-upload-url"), resident(b),
                "{\"contentType\":\"application/pdf\",\"sizeBytes\":100}", 403);
    }

    // ---- DP-005 ----

    @Test
    void everyCommitteeRolePostsAsTheCommittee() throws Exception {
        Tenant t = fixtures.tenant();
        String post = "{\"title\":\"Lift\",\"body\":\"Work starts Monday\"}";
        for (String role : List.of("SUPER_ADMIN", "ADMIN", "ACCOUNTANT", "AUDITOR")) {
            JsonNode d = json(call(post("/api/v1/community/discussions"), staff(t, role), post, 200));
            assertEquals("ADMIN", d.get("authorType").asText(), role);
            assertEquals("ADMIN", json(call(post("/api/v1/community/discussions/" + d.get("id").asText() + "/replies"),
                    staff(t, role), "{\"body\":\"Done\"}", 200)).get("authorType").asText(), role);
        }
        assertEquals("RESIDENT", json(call(post("/api/v1/community/discussions"), resident(t), post, 200)).get("authorType").asText());
    }

    @Test
    void anAdminRemovesADiscussion_onlyInTheirSociety() throws Exception {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        Discussion mine = discussion(a);
        Discussion theirs = discussion(b);

        call(delete("/api/v1/community/admin/discussions/" + theirs.getId()), admin(a), null, 404);
        call(delete("/api/v1/community/admin/discussions/" + mine.getId()), resident(a), null, 403);
        call(delete("/api/v1/community/admin/discussions/" + mine.getId()), admin(a), null, 204);
        call(delete("/api/v1/community/admin/discussions/" + mine.getId()), admin(a), null, 404);

        assertEquals(0, json(call(get("/api/v1/community/discussions"), resident(a), null, 200)).size());
        assertEquals(1, json(call(get("/api/v1/community/discussions"), resident(b), null, 200)).size());
        assertTrue(asSystem(() -> discussionRepository.findById(mine.getId()).orElseThrow()).isRemoved(), "kept, flagged");
    }

    @Test
    void anAdminRemovesAPoll_itDisappearsAndCannotBeVotedOn() throws Exception {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        JsonNode poll = json(call(post("/api/v1/community/admin/polls"), admin(a),
                "{\"title\":\"Paint colour\",\"options\":[\"Blue\",\"Green\"]}", 200));
        String pollId = poll.get("id").asText();
        String optionId = poll.get("options").get(0).get("id").asText();

        call(delete("/api/v1/community/admin/polls/" + pollId), admin(b), null, 404);
        call(delete("/api/v1/community/admin/polls/" + pollId), resident(a), null, 403);
        call(delete("/api/v1/community/admin/polls/" + pollId), admin(a), null, 204);

        assertEquals(0, json(call(get("/api/v1/community/polls"), resident(a), null, 200)).size());
        call(post("/api/v1/community/resident/polls/" + pollId + "/vote"), resident(a),
                "{\"optionId\":\"" + optionId + "\"}", 404);
        call(post("/api/v1/community/admin/polls/" + pollId + "/close"), admin(a), null, 404);
        assertEquals(Boolean.TRUE, asSystem(() -> jdbc.queryForObject("SELECT is_removed FROM polls WHERE id = ?",
                Boolean.class, UUID.fromString(pollId))));
    }

    // ---- HD-002 ----

    @Test
    void adminsManageCategories_andOneInUseIsDeactivatedNotDeleted() throws Exception {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        String base = "/api/v1/admin/helpdesk/categories";

        JsonNode created = json(call(post(base), admin(a), "{\"name\":\"  Plumbing \"}", 200));
        assertEquals("Plumbing", created.get("name").asText());
        String id = created.get("id").asText();
        call(post(base), admin(a), "{\"name\":\"plumbing\"}", 409);
        call(post(base), admin(a), "{\"name\":\" \"}", 400);
        assertEquals("Water and plumbing",
                json(call(put(base + "/" + id), admin(a), "{\"name\":\"Water and plumbing\"}", 200)).get("name").asText());

        // A resident files a complaint under it; now it can only be deactivated.
        call(post("/api/v1/resident/helpdesk/complaints"), resident(a),
                "{\"categoryId\":\"" + id + "\",\"title\":\"Leak\",\"description\":\"Water\"}", 200);
        call(delete(base + "/" + id), admin(a), null, 409);
        assertFalse(json(call(post(base + "/" + id + "/deactivate"), admin(a), null, 200)).get("active").asBoolean());

        assertFalse(field(json(call(get("/api/v1/resident/helpdesk/categories"), resident(a), null, 200)), "id").contains(id),
                "residents are not offered an inactive category");
        assertTrue(field(json(call(get(base), staff(a, "AUDITOR"), null, 200)), "id").contains(id), "admins still see it");
        call(post("/api/v1/resident/helpdesk/complaints"), resident(a),
                "{\"categoryId\":\"" + id + "\",\"title\":\"Again\",\"description\":\"Water\"}", 400);
        call(post(base + "/" + id + "/activate"), admin(a), null, 200);

        // An unused category can be deleted.
        String spare = json(call(post(base), admin(a), "{\"name\":\"Spare\"}", 200)).get("id").asText();
        call(delete(base + "/" + spare), admin(a), null, 204);

        // Another society's admin, and non-admins, cannot touch it.
        call(put(base + "/" + id), admin(b), "{\"name\":\"Mine now\"}", 404);
        call(post(base + "/" + id + "/deactivate"), admin(b), null, 404);
        call(delete(base + "/" + id), admin(b), null, 404);
        call(post(base), staff(a, "AUDITOR"), "{\"name\":\"X\"}", 403);
        call(post(base), resident(a), "{\"name\":\"X\"}", 403);
    }

    // ---- AL-003 ----

    @Test
    void theAuditLogFiltersByActorActionModuleAndDates_withinTheCallersSocietyOnly() throws Exception {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        UUID other = UUID.randomUUID();
        audit(a, a.admin().getId(), "HELPDESK", "CREATE_CATEGORY", "2026-11-30T23:00:00+05:30");
        audit(a, a.admin().getId(), "ACCOUNTING", "CREATE_SPECIAL_CHARGE", "2026-12-01T00:30:00+05:30");
        audit(a, other, "ACCOUNTING", "VOID_BILL", "2026-12-05T12:00:00+05:30");
        audit(b, b.admin().getId(), "ACCOUNTING", "VOID_BILL", "2026-12-05T12:00:00+05:30");
        String base = "/api/v1/admin/audit";

        MvcResult all = call(get(base), staff(a, "AUDITOR"), null, 200);
        assertEquals("3", all.getResponse().getHeader("X-Total-Count"));
        assertEquals(List.of("VOID_BILL", "CREATE_SPECIAL_CHARGE", "CREATE_CATEGORY"), field(json(all), "action"));

        assertEquals(List.of("VOID_BILL"), field(json(call(get(base + "?actorId=" + other), admin(a), null, 200)), "action"));
        assertEquals(List.of("VOID_BILL"), field(json(call(get(base + "?action=void_bill"), admin(a), null, 200)), "action"));
        assertEquals(2, json(call(get(base + "?module=ACCOUNTING"), admin(a), null, 200)).size());
        // IST days: 00:30 IST on 1 Dec is 30 Nov in UTC, and still counts as 1 Dec.
        assertEquals(List.of("CREATE_SPECIAL_CHARGE"),
                field(json(call(get(base + "?from=2026-12-01&to=2026-12-01"), admin(a), null, 200)), "action"));
        assertEquals(List.of("CREATE_CATEGORY"), field(json(call(get(base + "?to=2026-11-30"), admin(a), null, 200)), "action"));

        MvcResult page = call(get(base + "?page=1&size=2"), admin(a), null, 200);
        assertEquals(List.of("CREATE_CATEGORY"), field(json(page), "action"));
        assertEquals("3", page.getResponse().getHeader("X-Total-Count"));

        call(get(base + "?size=501"), admin(a), null, 400);
        call(get(base + "?from=2026-12-02&to=2026-12-01"), admin(a), null, 400);
        call(get(base + "/" + b.id()), staff(a, "SUPER_ADMIN"), null, 403);
        assertEquals(3, json(call(get(base + "/" + a.id()), staff(a, "SUPER_ADMIN"), null, 200)).size());
        call(get(base), resident(a), null, 403);
    }

    // ---- helpers ----

    private Notice notice(Tenant t, String title, LocalDate expiry) {
        return asSystem(() -> noticeRepository.save(Notice.builder().societyId(t.id()).title(title).body("...")
                .expiryDate(expiry).postedBy(t.admin().getId()).build()));
    }

    private Meeting meeting(Tenant t, String title, String agenda, int daysFromNow) {
        return asSystem(() -> meetingRepository.save(Meeting.builder().societyId(t.id()).title(title).agenda(agenda)
                .venue("Clubhouse").scheduledAt(AppTime.now().plusDays(daysFromNow).toOffsetDateTime()).scheduledBy(t.admin().getId()).build()));
    }

    private Discussion discussion(Tenant t) {
        return asSystem(() -> discussionRepository.save(Discussion.builder().societyId(t.id()).title("Lift")
                .body("The lift is slow").authorId(t.resident().getId()).authorType("RESIDENT").build()));
    }

    private void audit(Tenant t, UUID actor, String module, String action, String at) {
        asSystem(() -> jdbc.update("INSERT INTO audit_log (society_id, actor_id, actor_type, module, action, created_at) "
                + "VALUES (?, ?, 'ADMIN', ?, ?, ?::timestamptz)", t.id(), actor, module, action, at));
    }
}
