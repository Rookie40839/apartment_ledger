package com.apartmentledger.ads;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static com.apartmentledger.config.rls.TestScopes.asTenant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** DS2: house ads. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class HouseAdsIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private AdRepository adRepository;

    private String residentToken(Tenant t) {
        return "Bearer " + jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT",
                t.flat().getId());
    }

    private String adminToken(Tenant t, String... roles) {
        return "Bearer " + jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of(roles), "ADMIN", null);
    }

    private MockHttpServletRequestBuilder ads(Tenant t, String placement, String screen) {
        return get("/api/v1/ads").param("placement", placement).param("screen", screen)
                .header("Authorization", residentToken(t));
    }

    /** Saves an ad directly; [societyId] null means global. Titles are unique per test. */
    private Ad ad(UUID societyId, String title, LocalDate starts, LocalDate ends, String placement) {
        return asSystem(() -> adRepository.save(Ad.builder().societyId(societyId).title(title)
                .linkUrl("https://example.com/" + title).placement(placement).startsOn(starts).endsOn(ends)
                .active(true).weight(1).createdBy(UUID.randomUUID()).updatedAt(OffsetDateTime.now()).build()));
    }

    @Test
    void anExpiredAdIsNotReturned_aRunningOneIs() throws Exception {
        Tenant t = fixtures.tenant();
        LocalDate today = AppTime.today();
        ad(t.id(), "old-" + t.id(), today.minusDays(10), today.minusDays(1), "TOP");
        ad(t.id(), "later-" + t.id(), today.plusDays(1), today.plusDays(5), "TOP");
        mockMvc.perform(ads(t, "TOP", "HOME")).andExpect(status().isNoContent());

        Tenant u = fixtures.tenant(); // a fresh society, so no cached result
        Ad running = ad(u.id(), "now-" + u.id(), today, today, "TOP");
        mockMvc.perform(ads(u, "TOP", "HOME"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(running.getId().toString()))
                .andExpect(jsonPath("$.placement").value("TOP"))
                .andExpect(jsonPath("$.linkUrl").value("https://example.com/now-" + u.id()));
        mockMvc.perform(ads(u, "BOTTOM", "HOME")).andExpect(status().isNoContent());
    }

    @Test
    void societyAsAdIsNotShownToSocietyB() throws Exception {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        LocalDate today = AppTime.today();
        Ad onlyA = ad(a.id(), "only-a-" + a.id(), today.minusDays(1), today.plusDays(1), "BOTTOM");
        mockMvc.perform(ads(a, "BOTTOM", "HOME")).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(onlyA.getId().toString()));
        mockMvc.perform(ads(b, "BOTTOM", "HOME")).andExpect(status().isNoContent());

        // Row level security agrees: in B's scope A's ad does not exist.
        assertThat(asTenant(b.id(), () -> adRepository.findById(onlyA.getId()))).isEmpty();
        assertThat(asTenant(a.id(), () -> adRepository.findById(onlyA.getId()))).isPresent();
    }

    @Test
    void aTenantCannotWriteAGlobalAdOrAnotherSocietysAd_onlySystemScopeCan() {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        LocalDate today = AppTime.today();
        for (UUID target : new UUID[] {null, b.id()}) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> asTenant(a.id(), () -> adRepository.saveAndFlush(
                    Ad.builder().societyId(target).title("sneaky").linkUrl("https://x.example").placement("TOP")
                            .startsOn(today).endsOn(today).active(true).weight(1).createdBy(UUID.randomUUID())
                            .updatedAt(OffsetDateTime.now()).build())))
                    .as("society A writing an ad for %s", target == null ? "everyone" : "society B")
                    .isInstanceOf(Exception.class);
        }
        // A global ad written in system scope is visible inside a tenant's scope.
        Ad global = ad(null, "global-" + a.id(), today, today, "BOTTOM");
        assertThat(asTenant(b.id(), () -> adRepository.findById(global.getId()))).isPresent();
        asSystem(() -> adRepository.deleteById(global.getId()));
    }

    @Test
    void excludedScreensGetNoAd_otherScreensDo() throws Exception {
        Tenant t = fixtures.tenant();
        LocalDate today = AppTime.today();
        ad(t.id(), "x-" + t.id(), today, today.plusDays(3), "TOP");
        for (String screen : AdService.EXCLUDED_SCREENS) {
            mockMvc.perform(ads(t, "TOP", screen)).andExpect(status().isNoContent());
            mockMvc.perform(ads(t, "TOP", screen.toLowerCase())).andExpect(status().isNoContent());
        }
        mockMvc.perform(ads(t, "TOP", "DUES")).andExpect(status().isOk());
    }

    @Test
    void badPlacementOrScreenIs400_andSigningInIsRequired() throws Exception {
        Tenant t = fixtures.tenant();
        mockMvc.perform(ads(t, "SIDE", "HOME")).andExpect(status().isBadRequest());
        mockMvc.perform(ads(t, "TOP", "home page!")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/ads").param("placement", "TOP").header("Authorization", residentToken(t)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/ads").param("placement", "TOP").param("screen", "HOME"))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void onlyPlatformAdminsManageAds_andAGlobalAdReachesEverySocietyAtOnce() throws Exception {
        Tenant t = fixtures.tenant();
        Tenant other = fixtures.tenant();
        LocalDate today = AppTime.today();
        String body = """
                {"title":"Metro Movers","body":"Flat shifting quote in 24 hours","linkUrl":"https://movers.example.com",
                 "placement":"TOP","startsOn":"%s","endsOn":"%s","weight":5}
                """.formatted(today, today.plusDays(30));

        // Seen once with no ad, so the empty result is cached for this society.
        mockMvc.perform(ads(other, "TOP", "HOME")).andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/platform/ads").header("Authorization", adminToken(t, "SUPER_ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/platform/ads").header("Authorization", residentToken(t)))
                .andExpect(status().isForbidden());

        String platform = adminToken(t, "ADMIN", "PLATFORM_ADMIN");
        String created = mockMvc.perform(post("/api/v1/platform/ads").header("Authorization", platform)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.societyId").doesNotExist())
                .andExpect(jsonPath("$.weight").value(5))
                .andReturn().getResponse().getContentAsString();
        String id = com.jayway.jsonpath.JsonPath.read(created, "$.id");

        // The create bumped the cache version, so the other society sees it now, not in 5 minutes.
        mockMvc.perform(ads(other, "TOP", "HOME")).andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Metro Movers"));

        mockMvc.perform(delete("/api/v1/platform/ads/" + id).header("Authorization", platform))
                .andExpect(status().isNoContent());
        mockMvc.perform(ads(other, "TOP", "HOME")).andExpect(status().isNoContent());
    }

    @Test
    void platformInputIsChecked_httpsOnly_datesInOrder_imagesFromTheUploadLink() throws Exception {
        Tenant t = fixtures.tenant();
        String platform = adminToken(t, "ADMIN", "PLATFORM_ADMIN");
        LocalDate today = AppTime.today();
        String[] bad = {
            "{\"title\":\"x\",\"linkUrl\":\"http://plain.example.com\",\"placement\":\"TOP\",\"startsOn\":\"%1$s\",\"endsOn\":\"%1$s\"}",
            "{\"title\":\"x\",\"linkUrl\":\"javascript:alert(1)\",\"placement\":\"TOP\",\"startsOn\":\"%1$s\",\"endsOn\":\"%1$s\"}",
            "{\"title\":\"x\",\"linkUrl\":\"https://ok.example.com\",\"placement\":\"TOP\",\"startsOn\":\"%1$s\",\"endsOn\":\"%2$s\"}",
            "{\"title\":\"x\",\"linkUrl\":\"https://ok.example.com\",\"placement\":\"TOP\",\"startsOn\":\"%1$s\",\"endsOn\":\"%1$s\",\"imageS3Key\":\"societies/abc/secret.pdf\"}",
            "{\"title\":\"x\",\"linkUrl\":\"https://ok.example.com\",\"placement\":\"TOP\",\"startsOn\":\"%1$s\",\"endsOn\":\"%1$s\",\"weight\":0}",
            "{\"title\":\"\",\"linkUrl\":\"https://ok.example.com\",\"placement\":\"TOP\",\"startsOn\":\"%1$s\",\"endsOn\":\"%1$s\"}",
            "{\"title\":\"x\",\"linkUrl\":\"https://ok.example.com\",\"placement\":\"TOP\",\"startsOn\":\"%1$s\",\"endsOn\":\"%1$s\",\"societyId\":\"%3$s\"}",
        };
        for (String b : bad) {
            mockMvc.perform(post("/api/v1/platform/ads").header("Authorization", platform).contentType(MediaType.APPLICATION_JSON)
                    .content(b.formatted(today, today.minusDays(1), UUID.randomUUID()))).andExpect(status().isBadRequest());
        }
        mockMvc.perform(post("/api/v1/platform/ads/image-upload-url").header("Authorization", platform)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"contentType\":\"image/png\",\"sizeBytes\":2048}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.s3Key").value(org.hamcrest.Matchers.matchesPattern("ads/[0-9a-f-]{36}\\.png")));
        mockMvc.perform(post("/api/v1/platform/ads/image-upload-url").header("Authorization", platform)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"contentType\":\"image/svg+xml\",\"sizeBytes\":2048}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/platform/ads/image-upload-url").header("Authorization", platform)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"contentType\":\"image/png\",\"sizeBytes\":2000000}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void weightedPickNeverReturnsSomethingOutsideTheList() {
        var a = new AdService.Candidate(UUID.randomUUID(), "a", null, null, "https://a.example", 1);
        var b = new AdService.Candidate(UUID.randomUUID(), "b", null, null, "https://b.example", 99);
        int bCount = 0;
        for (int i = 0; i < 2000; i++) {
            if (AdService.byWeight(List.of(a, b)) == b) bCount++;
        }
        assertThat(bCount).isGreaterThan(1800); // ~99% expected
    }
}
