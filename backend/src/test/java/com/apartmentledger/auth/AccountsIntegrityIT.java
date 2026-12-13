package com.apartmentledger.auth;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.entity.InviteToken;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.InviteTokenRepository;
import com.apartmentledger.common.HashUtils;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

/** FX4: one account per email (case-insensitive), single-use invites under concurrency, verified emails. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class AccountsIntegrityIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private AdminRepository adminRepository;
    @Autowired private FlatRepository flatRepository;
    @Autowired private InviteTokenRepository inviteTokenRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private StringRedisTemplate redis;

    @Test
    void loginIgnoresTheCaseAndSpacesOfTheEmail() throws Exception {
        Tenant t = fixtures.tenant();
        String tag = UUID.randomUUID().toString().substring(0, 8);
        asSystem(() -> {
            Admin admin = adminRepository.findById(t.admin().getId()).orElseThrow();
            admin.setEmail("foo_" + tag + "@x.com");
            admin.setPasswordHash(passwordEncoder.encode("Password123"));
            adminRepository.save(admin);
        });

        int status = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\" Foo_" + tag + "@X.com \",\"password\":\"Password123\"}"))
                .andReturn().getResponse().getStatus();

        assertEquals(200, status);
    }

    @Test
    void registrationNeedsAVerifiedEmail() throws Exception {
        Tenant t = fixtures.tenant();
        String token = residentInvite(t);
        String email = "new_" + UUID.randomUUID().toString().substring(0, 8) + "@x.com";

        assertEquals(400, registerResident(token, email, null), "no proof of the email");
        assertEquals(400, registerResident(token, email, "wrong-token"), "a token that was never issued");

        redis.opsForValue().set("verified:" + email, "proof-1", Duration.ofMinutes(5));
        assertEquals(201, registerResident(token, email.toUpperCase(), "proof-1"),
                "the proof issued for the email, whatever its case");
        assertEquals(null, redis.opsForValue().get("verified:" + email), "the proof is single-use");
    }

    @Test
    void anEmailUsedByAnAdminAnywhereCannotRegisterAsAResident() throws Exception {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        String token = residentInvite(b);
        String adminEmail = a.admin().getEmail();
        redis.opsForValue().set("verified:" + adminEmail, "proof-2", Duration.ofMinutes(5));

        assertEquals(409, registerResident(token, adminEmail, "proof-2"));
    }

    @Test
    void twoRegistrationsRacingOnOneInviteUseItOnce() throws Exception {
        Tenant t = fixtures.tenant();
        String token = residentInvite(t);
        List<String> emails = List.of(
                "race1_" + UUID.randomUUID().toString().substring(0, 8) + "@x.com",
                "race2_" + UUID.randomUUID().toString().substring(0, 8) + "@x.com");
        for (String e : emails) {
            redis.opsForValue().set("verified:" + e, "proof-" + e, Duration.ofMinutes(5));
        }

        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Integer> statuses = new ArrayList<>();
        try {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>();
            for (String e : emails) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return registerResident(token, e, "proof-" + e);
                }));
            }
            ready.await(10, TimeUnit.SECONDS);
            go.countDown();
            for (Future<Integer> f : futures) {
                statuses.add(f.get(60, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(List.of(201, 400), statuses.stream().sorted().toList(), "one wins, one is told the invite is used");
    }

    // --- helpers ---

    /** A RESIDENT invite for a new vacant flat of the tenant's society; returns the raw token. */
    private String residentInvite(Tenant t) {
        String raw = UUID.randomUUID().toString();
        asSystem(() -> {
            Flat flat = flatRepository.save(Flat.builder().societyId(t.id())
                    .flatNumber("V" + ThreadLocalRandom.current().nextInt(100_000)).block("B").floor(2)
                    .status("VACANT").build());
            inviteTokenRepository.save(InviteToken.builder()
                    .societyId(t.id())
                    .flatId(flat.getId())
                    .targetRole("RESIDENT")
                    .preAssignedAptCode(t.society().getAptCodePrefix() + String.format("%03d",
                            ThreadLocalRandom.current().nextInt(100, 999)))
                    .email("invitee@x.com")
                    .tokenHash(HashUtils.sha256(raw))
                    .expiresAt(Instant.now().plus(7, ChronoUnit.DAYS))
                    .used(false)
                    .build());
        });
        return raw;
    }

    private int registerResident(String token, String email, String emailProof) throws Exception {
        String proof = emailProof == null ? "null" : "\"" + emailProof + "\"";
        String mobile = "9" + String.format("%09d", ThreadLocalRandom.current().nextInt(1_000_000_000));
        String body = """
                {"token":"%s","fullName":"New Resident","email":"%s","mobile":"%s","password":"Password123",
                 "ownershipType":"OWNER","moveInDate":"2026-12-01","emailVerificationToken":%s}"""
                .formatted(token, email, mobile, proof);
        return mockMvc.perform(post("/api/v1/residents/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getStatus();
    }
}
