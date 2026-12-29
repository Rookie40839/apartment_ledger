package com.apartmentledger.auth;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.auth.approval.PlatformAdminSync;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.entity.InviteToken;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.InviteTokenRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.auth.service.OtpService;
import com.apartmentledger.common.HashUtils;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.email.EmailSender;
import com.apartmentledger.support.Mail;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * FT5: registrations whose location is missing, inaccurate or far from the society wait for
 * approval; pending and rejected accounts cannot sign in; approvers stay in their own society.
 * ItFixtures societies sit at 12.9716, 77.5946; max accuracy is 100 m and the radius 500 m.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class RegistrationApprovalIT extends PostgresRedisIT {

    private static final String HERE = "\"lat\":12.9716000,\"lng\":77.5946000";
    private static final String FAR = "\"lat\":13.0716000,\"lng\":77.5946000";   // about 11 km north
    private static final String PASSWORD = "Password123";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private StringRedisTemplate redis;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired private FlatRepository flatRepository;
    @Autowired private InviteTokenRepository inviteTokenRepository;
    @Autowired private ResidentRepository residentRepository;
    @Autowired private AdminRepository adminRepository;
    @Autowired private SocietyRepository societyRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private OtpService otpService;
    @Autowired private PlatformAdminSync.Updater platformAdmins;
    @MockBean private EmailSender emailSender;

    @AfterEach
    void noPlatformAdminsLeftBehind() {
        platformAdmins.sync(Set.of());
    }

    // ---- helpers ----

    private MvcResult call(MockHttpServletRequestBuilder req, String auth, String json, int expected) throws Exception {
        if (json != null) req = req.contentType(MediaType.APPLICATION_JSON).content(json);
        if (auth != null) req = req.header("Authorization", auth);
        return mockMvc.perform(req).andExpect(status().is(expected)).andReturn();
    }

    private JsonNode json(MvcResult r) throws Exception {
        return objectMapper.readTree(r.getResponse().getContentAsString());
    }

    private String staff(Tenant t, String role) {
        return "Bearer " + jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of(role), "ADMIN", null);
    }

    private static String email(String tag) {
        return tag + "_" + UUID.randomUUID().toString().substring(0, 8) + "@it.test";
    }

    private static String mobile() {
        return "9" + String.format("%09d", ThreadLocalRandom.current().nextInt(1_000_000_000));
    }

    private String proof(String email) {
        String proof = "proof-" + UUID.randomUUID();
        redis.opsForValue().set("verified:" + email, proof, Duration.ofMinutes(5));
        return proof;
    }

    /** An invite for a new vacant flat (RESIDENT) or no flat (ADMIN roles); returns the raw token. */
    private String invite(Tenant t, String role, String email, Flat[] flatOut) {
        String raw = UUID.randomUUID().toString();
        asSystem(() -> {
            Flat flat = null;
            if ("RESIDENT".equals(role)) {
                flat = flatRepository.save(Flat.builder().societyId(t.id())
                        .flatNumber("P" + ThreadLocalRandom.current().nextInt(100_000)).block("C").floor(3)
                        .status("VACANT").build());
                if (flatOut != null) flatOut[0] = flat;
            }
            inviteTokenRepository.save(InviteToken.builder().societyId(t.id())
                    .flatId(flat == null ? null : flat.getId()).targetRole(role)
                    .preAssignedAptCode(flat == null ? null : t.society().getAptCodePrefix()
                            + String.format("%03d", ThreadLocalRandom.current().nextInt(100, 999)))
                    .email(email).tokenHash(HashUtils.sha256(raw))
                    .expiresAt(Instant.now().plus(7, ChronoUnit.DAYS)).used(false).build());
            return null;
        });
        return raw;
    }

    /** Registers a resident; location is a JSON fragment such as HERE + ",\"locationAccuracyM\":20", or "". */
    private JsonNode registerResident(Tenant t, String email, String location, Flat[] flatOut) throws Exception {
        String body = "{\"token\":\"" + invite(t, "RESIDENT", email, flatOut) + "\",\"fullName\":\"Asha Rao\",\"email\":\"" + email
                + "\",\"mobile\":\"" + mobile() + "\",\"password\":\"" + PASSWORD
                + "\",\"ownershipType\":\"OWNER\",\"moveInDate\":\"2026-12-01\",\"emailVerificationToken\":\"" + proof(email) + "\""
                + (location.isEmpty() ? "" : "," + location) + "}";
        return json(call(post("/api/v1/residents/register"), null, body, 201));
    }

    private MvcResult login(String email, int expected) throws Exception {
        return call(post("/api/v1/auth/login"), null, "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}", expected);
    }

    private void assertCode(MvcResult r, String code) throws Exception {
        assertEquals(code, json(r).get("code").asText(), r.getResponse().getContentAsString());
    }

    private Resident resident(UUID id) {
        return asSystem(() -> residentRepository.findById(id).orElseThrow());
    }

    private Flat flat(UUID id) {
        return asSystem(() -> flatRepository.findById(id).orElseThrow());
    }

    // ---- the rule ----

    @Test
    void goodGpsIsActiveAtOnce_andTheFlatIsOccupied() throws Exception {
        Tenant t = fixtures.tenant();
        Flat[] flat = new Flat[1];
        String email = email("good");
        JsonNode reg = registerResident(t, email, HERE + ",\"locationAccuracyM\":20", flat);

        assertEquals("ACTIVE", reg.get("status").asText());
        assertEquals("GREEN", reg.get("locationMatch").asText());
        assertEquals("OCCUPIED", flat(flat[0].getId()).getStatus());
        assertNotNull(json(login(email, 200)).get("accessToken"));
        verify(emailSender, never()).send(Mail.mail(t.admin().getEmail(), "Approval needed", null));
    }

    @Test
    void noGpsWaitsForApproval_cannotSignIn_andApprovalLetsThemIn() throws Exception {
        Tenant t = fixtures.tenant();
        Flat[] flat = new Flat[1];
        String email = email("nogps");
        JsonNode reg = registerResident(t, email, "", flat);
        UUID id = UUID.fromString(reg.get("residentId").asText());

        assertEquals("PENDING_APPROVAL", reg.get("status").asText());
        assertEquals("VACANT", flat(flat[0].getId()).getStatus(), "not occupied until approved");
        assertCode(login(email, 403), "ACCOUNT_PENDING_APPROVAL");
        verify(emailSender).send(Mail.mail(t.admin().getEmail(), "Approval needed", "no location"));

        // OTP sign-in is refused the same way.
        String otp = otpService.generateOtp(email, "LOGIN");
        assertCode(call(post("/api/v1/auth/otp/login"), null, "{\"identifier\":\"" + email + "\",\"otp\":\"" + otp + "\"}", 403),
                "ACCOUNT_PENDING_APPROVAL");

        JsonNode pending = json(call(get("/api/v1/admin/approvals"), staff(t, "ADMIN"), null, 200));
        assertEquals(1, pending.size());
        assertEquals("RESIDENT", pending.get(0).get("type").asText());
        assertEquals(id.toString(), pending.get(0).get("id").asText());
        assertTrue(pending.get(0).get("distanceM").isNull());

        JsonNode decision = json(call(post("/api/v1/admin/approvals/resident/" + id + "/approve"), staff(t, "SUPER_ADMIN"), null, 200));
        assertEquals("ACTIVE", decision.get("status").asText());
        Resident approved = resident(id);
        assertEquals(t.admin().getId(), approved.getDecidedBy());
        assertNotNull(approved.getDecidedAt());
        assertEquals("OCCUPIED", flat(flat[0].getId()).getStatus());
        assertNotNull(json(login(email, 200)).get("accessToken"));
        verify(emailSender).send(Mail.mail(email, "approved", null));
        assertEquals(0, json(call(get("/api/v1/admin/approvals"), staff(t, "ADMIN"), null, 200)).size());

        call(post("/api/v1/admin/approvals/resident/" + id + "/approve"), staff(t, "ADMIN"), null, 409);
    }

    @Test
    void inaccurateOrFarAwayAlsoWait_andApproversSeeDistanceAndAccuracy() throws Exception {
        Tenant t = fixtures.tenant();
        assertEquals("PENDING_APPROVAL", registerResident(t, email("vague"), HERE + ",\"locationAccuracyM\":250", null)
                .get("status").asText());
        assertEquals("PENDING_APPROVAL", registerResident(t, email("noacc"), HERE, null).get("status").asText());
        assertEquals("PENDING_APPROVAL", registerResident(t, email("far"), FAR + ",\"locationAccuracyM\":10", null)
                .get("status").asText());

        JsonNode pending = json(call(get("/api/v1/admin/approvals"), staff(t, "ADMIN"), null, 200));
        assertEquals(3, pending.size());
        assertEquals(250, pending.get(0).get("accuracyM").asInt());
        assertEquals(0, pending.get(0).get("distanceM").asLong());
        long far = pending.get(2).get("distanceM").asLong();
        assertTrue(far > 11_000 && far < 11_300, "about 11.1 km, was " + far);
        assertEquals(10, pending.get(2).get("accuracyM").asInt());
    }

    @Test
    void rejectionNeedsAReason_isStored_andTheAccountStaysOut() throws Exception {
        Tenant t = fixtures.tenant();
        String email = email("reject");
        UUID id = UUID.fromString(registerResident(t, email, "", null).get("residentId").asText());
        String path = "/api/v1/admin/approvals/resident/" + id + "/reject";

        call(post(path), staff(t, "ADMIN"), null, 400);
        call(post(path), staff(t, "ADMIN"), "{\"reason\":\"   \"}", 400);
        call(post(path), staff(t, "ADMIN"), "{\"reason\":\"Not a resident of this flat\"}", 200);

        Resident rejected = resident(id);
        assertEquals("REJECTED", rejected.getStatus());
        assertEquals("Not a resident of this flat", rejected.getRejectionReason());
        assertCode(login(email, 403), "ACCOUNT_REJECTED");
        verify(emailSender).send(Mail.mail(email, "not approved", "Not a resident of this flat"));
        call(post("/api/v1/admin/approvals/resident/" + id + "/approve"), staff(t, "ADMIN"), null, 409);
    }

    @Test
    void anAdminOfAnotherSocietyCannotDecide_andOnlyAdminsMay() throws Exception {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        UUID id = UUID.fromString(registerResident(a, email("cross"), "", null).get("residentId").asText());

        call(post("/api/v1/admin/approvals/resident/" + id + "/approve"), staff(b, "SUPER_ADMIN"), null, 404);
        call(post("/api/v1/admin/approvals/resident/" + id + "/reject"), staff(b, "ADMIN"), "{\"reason\":\"x\"}", 404);
        assertEquals(0, json(call(get("/api/v1/admin/approvals"), staff(b, "ADMIN"), null, 200)).size());
        call(post("/api/v1/admin/approvals/resident/" + id + "/approve"), staff(a, "ACCOUNTANT"), null, 403);
        call(get("/api/v1/admin/approvals"), staff(a, "AUDITOR"), null, 403);
        call(post("/api/v1/admin/approvals/flat/" + id + "/approve"), staff(a, "ADMIN"), null, 400);
        assertEquals("PENDING_APPROVAL", resident(id).getStatus());
    }

    @Test
    void anInvitedAdminWithoutLocationWaits_andIsApprovedByTheSociety() throws Exception {
        Tenant t = fixtures.tenant();
        String email = email("acct");
        String body = "{\"token\":\"" + invite(t, "ACCOUNTANT", email, null) + "\",\"fullName\":\"Ravi K\",\"email\":\"" + email
                + "\",\"mobile\":\"" + mobile() + "\",\"password\":\"" + PASSWORD + "\",\"emailVerificationToken\":\""
                + proof(email) + "\"}";
        JsonNode reg = json(call(post("/api/v1/admin/register"), null, body, 201));
        assertEquals("PENDING_APPROVAL", reg.get("status").asText());
        assertCode(login(email, 403), "ACCOUNT_PENDING_APPROVAL");

        JsonNode pending = json(call(get("/api/v1/admin/approvals"), staff(t, "ADMIN"), null, 200));
        assertEquals("ADMIN", pending.get(0).get("type").asText());
        assertEquals("ACCOUNTANT", pending.get(0).get("role").asText());
        call(post("/api/v1/admin/approvals/admin/" + reg.get("adminId").asText() + "/approve"), staff(t, "ADMIN"), null, 200);
        login(email, 200);

        String email2 = email("acct2");
        String body2 = "{\"token\":\"" + invite(t, "AUDITOR", email2, null) + "\",\"fullName\":\"Meera\",\"email\":\"" + email2
                + "\",\"mobile\":\"" + mobile() + "\",\"password\":\"" + PASSWORD + "\",\"emailVerificationToken\":\""
                + proof(email2) + "\"," + HERE + ",\"locationAccuracyM\":15}";
        assertEquals("PENDING_APPROVAL", json(call(post("/api/v1/admin/register"), null, body2, 201)).get("status").asText(),
                "W6: staff wait even with a perfect location");
        assertCode(login(email2, 403), "ACCOUNT_PENDING_APPROVAL");
        verify(emailSender).send(Mail.mail(t.admin().getEmail(), "AUDITOR", "Every staff account"));
    }

    // ---- W6: an invite belongs to one address, and a rejection is not for ever ----

    /** email null: the field is left out, as the forms that show the masked address do. */
    private MvcResult register(String role, String token, String email, String proof, int expected) throws Exception {
        boolean resident = "RESIDENT".equals(role);
        String body = "{\"token\":\"" + token + "\",\"fullName\":\"Asha Rao\",\"mobile\":\"" + mobile()
                + "\",\"password\":\"" + PASSWORD + "\",\"emailVerificationToken\":\"" + proof + "\""
                + (email == null ? "" : ",\"email\":\"" + email + "\"")
                + (resident ? ",\"ownershipType\":\"OWNER\",\"moveInDate\":\"2026-12-01\"" : "")
                + "," + HERE + ",\"locationAccuracyM\":20}";
        return call(post(resident ? "/api/v1/residents/register" : "/api/v1/admin/register"), null, body, expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"RESIDENT", "ADMIN", "ACCOUNTANT", "AUDITOR"})
    void anInviteWorksOnlyForItsOwnEmail(String role) throws Exception {
        Tenant t = fixtures.tenant();
        String invited = email("invited");
        String other = email("other");
        String token = invite(t, role, invited, null);

        MvcResult refused = register(role, token, other, proof(other), 400);
        assertEquals("This invite was sent to another email address. Ask your committee for an invite to your own email.",
                json(refused).get("message").asText());
        assertEquals(false, asSystem(() -> adminRepository.existsByEmail(other) || residentRepository.existsByEmail(other)));

        // The refused attempt did not use the invite up, and the case of the address does not matter.
        JsonNode reg = json(register(role, token, invited.toUpperCase(), proof(invited), 201));
        assertEquals("RESIDENT".equals(role) ? "ACTIVE" : "PENDING_APPROVAL", reg.get("status").asText());
    }

    @Test
    void theFormSeesAMaskedAddress_andTheServerEmailsTheCodeToTheRealOne() throws Exception {
        Tenant t = fixtures.tenant();
        String invited = email("masked");
        String token = invite(t, "RESIDENT", invited, null);

        String info = call(get("/api/v1/invite/" + token + "/info"), null, null, 200).getResponse().getContentAsString();
        assertEquals("m***@it.test", objectMapper.readTree(info).get("maskedEmail").asText());
        assertEquals(false, info.contains(invited), "the link alone does not reveal the address");

        call(post("/api/v1/invite/" + token + "/email-code"), null, null, 200);
        verify(emailSender).send(Mail.mail(invited, null, null));
        String otp = redis.opsForValue().get("otp:" + invited + ":REGISTRATION");
        String wrong = "000000".equals(otp) ? "111111" : "000000";
        call(post("/api/v1/invite/" + token + "/email-code/verify"), null, "{\"otp\":\"" + wrong + "\"}", 401);
        String proof = json(call(post("/api/v1/invite/" + token + "/email-code/verify"), null,
                "{\"otp\":\"" + otp + "\"}", 200)).get("verificationToken").asText();

        assertEquals(invited, json(register("RESIDENT", token, null, proof, 201)).get("email").asText());
        login(invited, 200);
        call(post("/api/v1/invite/" + token + "/email-code"), null, null, 400); // used
        call(post("/api/v1/invite/" + UUID.randomUUID() + "/email-code"), null, null, 404);
    }

    @Test
    void aRejectedPersonRegistersAgainAsANewRow() throws Exception {
        Tenant t = fixtures.tenant();
        String email = email("again");
        UUID first = UUID.fromString(registerResident(t, email, "", null).get("residentId").asText());
        register("RESIDENT", invite(t, "RESIDENT", email, null), email, proof(email), 409); // still waiting: one account per email
        call(post("/api/v1/admin/approvals/resident/" + first + "/reject"), staff(t, "ADMIN"), "{\"reason\":\"Wrong flat\"}", 200);
        assertCode(login(email, 403), "ACCOUNT_REJECTED");

        UUID second = UUID.fromString(registerResident(t, email, HERE + ",\"locationAccuracyM\":20", null)
                .get("residentId").asText());
        assertEquals(false, first.equals(second));
        assertEquals("REJECTED", resident(first).getStatus());
        assertEquals("Wrong flat", resident(first).getRejectionReason());
        login(email, 200);
        register("RESIDENT", invite(t, "RESIDENT", email, null), email, proof(email), 409); // active again
    }

    @Test
    void aRejectedStaffMemberCanComeBackAsAResident() throws Exception {
        Tenant t = fixtures.tenant();
        String email = email("switch");
        String adminId = json(register("AUDITOR", invite(t, "AUDITOR", email, null), email, proof(email), 201)).get("adminId").asText();
        call(post("/api/v1/admin/approvals/admin/" + adminId + "/reject"), staff(t, "ADMIN"), "{\"reason\":\"Not staff\"}", 200);
        registerResident(t, email, HERE + ",\"locationAccuracyM\":20", null);
        assertEquals("RESIDENT", jwtService.parseToken(json(login(email, 200)).get("accessToken").asText())
                .get("userType", String.class));
    }

    @Test
    void anApproverWhoIsNoLongerActiveCannotDecide() throws Exception {
        Tenant t = fixtures.tenant();
        String email = email("late");
        String adminId = json(register("ADMIN", invite(t, "ADMIN", email, null), email, proof(email), 201)).get("adminId").asText();
        asSystem(() -> {
            Admin a = adminRepository.findById(t.admin().getId()).orElseThrow();
            a.setStatus("INACTIVE");
            return adminRepository.save(a);
        });
        call(post("/api/v1/admin/approvals/admin/" + adminId + "/approve"), staff(t, "ADMIN"), null, 403);
        assertCode(login(email, 403), "ACCOUNT_PENDING_APPROVAL");
    }

    @Test
    void refreshIsRefusedOnceAnAccountIsNoLongerActive() throws Exception {
        Tenant t = fixtures.tenant();
        String email = email("refresh");
        UUID id = UUID.fromString(registerResident(t, email, HERE + ",\"locationAccuracyM\":20", null)
                .get("residentId").asText());
        String refresh = json(login(email, 200)).get("refreshToken").asText();
        asSystem(() -> {
            Resident r = residentRepository.findById(id).orElseThrow();
            r.setStatus("REJECTED");
            return residentRepository.save(r);
        });
        assertCode(call(post("/api/v1/auth/refresh"), null, "{\"refreshToken\":\"" + refresh + "\"}", 403), "ACCOUNT_REJECTED");
    }

    // ---- societies and platform admins ----

    private JsonNode registerSociety(String adminEmail, String accuracy) throws Exception {
        String name = "Approval Heights " + UUID.randomUUID().toString().substring(0, 6);
        String body = "{\"name\":\"" + name + "\",\"addressStreet\":\"1 Main Rd\",\"addressCity\":\"Bengaluru\","
                + "\"addressState\":\"Karnataka\",\"addressPin\":\"560001\"," + HERE
                + (accuracy == null ? "" : ",\"locationAccuracyM\":" + accuracy)
                + ",\"flatCountApprox\":40,\"adminName\":\"Founder\",\"adminEmail\":\"" + adminEmail
                + "\",\"adminMobile\":\"" + mobile() + "\",\"adminPassword\":\"" + PASSWORD
                + "\",\"emailVerificationToken\":\"" + proof(adminEmail) + "\"}";
        return json(call(post("/api/v1/societies/register"), null, body, 201));
    }

    /** Makes the tenant's admin a platform admin with a known password; returns their login token. */
    private String platformAdminToken(Tenant t) throws Exception {
        asSystem(() -> {
            Admin a = adminRepository.findById(t.admin().getId()).orElseThrow();
            a.setPasswordHash(passwordEncoder.encode(PASSWORD));
            return adminRepository.save(a);
        });
        platformAdmins.sync(Set.of(t.admin().getEmail().toUpperCase()));
        JsonNode tokens = json(login(t.admin().getEmail(), 200));
        return "Bearer " + tokens.get("accessToken").asText();
    }

    @Test
    void aSocietyWithAnInaccurateLocationWaitsForAPlatformAdmin() throws Exception {
        Tenant platform = fixtures.tenant();
        String token = platformAdminToken(platform);

        String founder = email("founder");
        JsonNode reg = registerSociety(founder, "400");
        UUID societyId = UUID.fromString(reg.get("societyId").asText());
        assertEquals("PENDING_APPROVAL", reg.get("status").asText());
        assertCode(login(founder, 403), "ACCOUNT_PENDING_APPROVAL");
        verify(emailSender, atLeastOnce()).send(Mail.mail(platform.admin().getEmail(), "Approval needed", "not accurate enough"));

        // Ordinary admins, even SUPER_ADMIN, cannot reach the platform endpoints.
        call(get("/api/v1/platform/societies/pending"), staff(platform, "SUPER_ADMIN"), null, 403);
        call(post("/api/v1/platform/societies/" + societyId + "/approve"), staff(platform, "SUPER_ADMIN"), null, 403);

        JsonNode pending = json(call(get("/api/v1/platform/societies/pending"), token, null, 200));
        JsonNode mine = null;
        for (JsonNode s : pending) if (s.get("id").asText().equals(societyId.toString())) mine = s;
        assertNotNull(mine);
        assertEquals(founder, mine.get("adminEmail").asText());
        assertEquals(400, mine.get("locationAccuracyM").asInt());

        call(post("/api/v1/platform/societies/" + societyId + "/approve"), token, null, 200);
        assertEquals("ACTIVE", asSystem(() -> societyRepository.findById(societyId).orElseThrow()).getStatus());
        login(founder, 200);
        call(post("/api/v1/platform/societies/" + societyId + "/approve"), token, null, 409);
    }

    @Test
    void aRejectedSocietyKeepsTheReason_andItsFounderCannotSignIn() throws Exception {
        Tenant platform = fixtures.tenant();
        String token = platformAdminToken(platform);
        String founder = email("founder");
        UUID societyId = UUID.fromString(registerSociety(founder, null).get("societyId").asText());

        call(post("/api/v1/platform/societies/" + societyId + "/reject"), token, "{}", 400);
        call(post("/api/v1/platform/societies/" + societyId + "/reject"), token, "{\"reason\":\"Duplicate of an existing society\"}", 200);
        var society = asSystem(() -> societyRepository.findById(societyId).orElseThrow());
        assertEquals("REJECTED", society.getStatus());
        assertEquals("Duplicate of an existing society", society.getRejectionReason());
        assertEquals(platform.admin().getId(), society.getDecidedBy());
        assertCode(login(founder, 403), "ACCOUNT_REJECTED");
    }

    @Test
    void aNewSocietyHasDocumentCategories() throws Exception {
        String society = registerSociety(email("founder"), "20").get("societyId").asText();
        assertEquals(java.util.List.of("Financial", "Meeting Minutes", "Other", "Policy"), asSystem(() -> jdbc.queryForList(
                "SELECT name FROM document_categories WHERE society_id = ?::uuid ORDER BY name", String.class, society)));
    }

    @Test
    void aNewSocietyHasComplaintCategories() throws Exception {
        String society = registerSociety(email("founder"), "20").get("societyId").asText();
        assertEquals(java.util.List.of("Common Area", "Electricity", "Lift", "Other", "Water"), asSystem(() -> jdbc.queryForList(
                "SELECT name FROM complaint_categories WHERE society_id = ?::uuid ORDER BY name", String.class, society)));
    }

    @Test
    void aSocietyWithAGoodLocationIsActiveAtOnce() throws Exception {
        String founder = email("founder");
        JsonNode reg = registerSociety(founder, "25");
        assertEquals("ACTIVE", reg.get("status").asText());
        login(founder, 200);
    }

    @Test
    void platformAdminsComeOnlyFromTheConfiguredList() throws Exception {
        Tenant t = fixtures.tenant();
        platformAdminToken(t);
        assertTrue(asSystem(() -> adminRepository.findById(t.admin().getId()).orElseThrow()).isPlatformAdmin());
        platformAdmins.sync(Set.of());
        assertEquals(false, asSystem(() -> adminRepository.findById(t.admin().getId()).orElseThrow()).isPlatformAdmin());
        JsonNode tokens = json(login(t.admin().getEmail(), 200));
        call(get("/api/v1/platform/societies/pending"), "Bearer " + tokens.get("accessToken").asText(), null, 403);
        assertNull(json(login(t.admin().getEmail(), 200)).get("code"));
    }
}
