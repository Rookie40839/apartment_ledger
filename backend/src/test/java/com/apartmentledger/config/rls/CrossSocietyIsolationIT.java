package com.apartmentledger.config.rls;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static com.apartmentledger.config.rls.TestScopes.asTenant;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.entity.Complaint;
import com.apartmentledger.operations.entity.ComplaintCategory;
import com.apartmentledger.operations.entity.DeviceToken;
import com.apartmentledger.operations.entity.Poll;
import com.apartmentledger.operations.repository.ComplaintCategoryRepository;
import com.apartmentledger.operations.repository.ComplaintRepository;
import com.apartmentledger.operations.repository.DeviceTokenRepository;
import com.apartmentledger.operations.repository.PollRepository;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Two societies, each with a bill, a complaint, a poll and a device token, read and written through
 * the application's own connection pool as the restricted role. The database itself, not the
 * service code, must keep each society to its own rows.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CrossSocietyIsolationIT extends PostgresRedisIT {

    @Autowired private ItFixtures fixtures;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private BillRepository billRepository;
    @Autowired private ComplaintRepository complaintRepository;
    @Autowired private ComplaintCategoryRepository categoryRepository;
    @Autowired private PollRepository pollRepository;
    @Autowired private DeviceTokenRepository deviceTokenRepository;

    private Tenant a;
    private Tenant b;
    /** table -> (society id -> that society's row id) */
    private Map<String, Map<UUID, UUID>> rows;

    @BeforeAll
    void seedTwoSocieties() {
        a = fixtures.tenant();
        b = fixtures.tenant();
        rows = Map.of(
                "bills", Map.of(a.id(), bill(a).getId(), b.id(), bill(b).getId()),
                "complaints", Map.of(a.id(), complaint(a).getId(), b.id(), complaint(b).getId()),
                "polls", Map.of(a.id(), poll(a).getId(), b.id(), poll(b).getId()),
                "device_tokens", Map.of(a.id(), deviceToken(a).getId(), b.id(), deviceToken(b).getId()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"bills", "complaints", "polls", "device_tokens"})
    void eachSocietySeesOnlyItsOwnRows(String table) {
        for (Tenant self : List.of(a, b)) {
            Tenant other = self == a ? b : a;
            List<UUID> societies = asTenant(self.id(), () -> jdbc.queryForList(
                    "SELECT DISTINCT society_id FROM " + table, UUID.class));
            assertEquals(List.of(self.id()), societies, table + ": only the caller's society is visible");

            List<UUID> ids = asTenant(self.id(), () -> jdbc.queryForList("SELECT id FROM " + table, UUID.class));
            assertTrue(ids.contains(rows.get(table).get(self.id())), table + ": own row visible");
            assertTrue(!ids.contains(rows.get(table).get(other.id())), table + ": other society's row hidden");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"bills", "complaints", "polls", "device_tokens"})
    void aSocietyCannotUpdateOrDeleteAnotherSocietysRows(String table) {
        UUID foreign = rows.get(table).get(b.id());
        int updated = asTenant(a.id(), () -> jdbc.update(
                "UPDATE " + table + " SET society_id = society_id WHERE id = ?", foreign));
        int deleted = asTenant(a.id(), () -> jdbc.update("DELETE FROM " + table + " WHERE id = ?", foreign));
        assertEquals(0, updated, table + ": update reached another society's row");
        assertEquals(0, deleted, table + ": delete reached another society's row");
        int stillThere = asSystem(() -> jdbc.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE id = ?", Integer.class, foreign));
        assertEquals(1, stillThere);
    }

    @ParameterizedTest
    @ValueSource(strings = {"bills", "complaints", "polls", "device_tokens"})
    void aSocietyCannotMoveItsRowIntoAnotherSociety(String table) {
        UUID own = rows.get(table).get(a.id());
        // WITH CHECK: the row would leave the caller's society.
        assertThrows(DataAccessException.class, () -> asTenant(a.id(), () -> jdbc.update(
                "UPDATE " + table + " SET society_id = ? WHERE id = ?", b.id(), own)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"bills", "complaints", "polls", "device_tokens"})
    void withNoScopeNothingIsVisible(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        assertEquals(0, count, table + ": fail closed when no society is set");
    }

    @Test
    void repositoriesCannotLoadAnotherSocietysRowsById() {
        asTenant(a.id(), () -> {
            assertTrue(billRepository.findById(rows.get("bills").get(b.id())).isEmpty());
            assertTrue(complaintRepository.findById(rows.get("complaints").get(b.id())).isEmpty());
            assertTrue(pollRepository.findById(rows.get("polls").get(b.id())).isEmpty());
            assertTrue(deviceTokenRepository.findById(rows.get("device_tokens").get(b.id())).isEmpty());
            assertTrue(billRepository.findById(rows.get("bills").get(a.id())).isPresent());
            return null;
        });
    }

    @Test
    void aDeviceTokenCannotBeRegisteredIntoAnotherSociety() {
        assertThrows(DataAccessException.class, () -> asTenant(a.id(), () -> jdbc.update(
                "INSERT INTO device_tokens (society_id, user_id, user_type, token, platform) VALUES (?, ?, 'RESIDENT', ?, 'ANDROID')",
                b.id(), b.resident().getId(), "tok-" + UUID.randomUUID())));
    }

    @Test
    void adminApiListsOnlyTheCallersBills() throws Exception {
        String tokenA = jwtService.generateAccessToken(a.admin().getId(), a.id(), List.of("ADMIN"), "ADMIN", null);
        mockMvc.perform(get("/api/v1/admin/accounting/bills").header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(rows.get("bills").get(a.id()).toString())))
                .andExpect(jsonPath("$[*].id", not(hasItem(rows.get("bills").get(b.id()).toString()))))
                .andExpect(jsonPath("$[*].societyId", not(hasItem(b.id().toString()))));
    }

    // --- seed rows, in system scope as the real write paths for other societies would need ---

    private Bill bill(Tenant t) {
        return fixtures.bill(t, 150_000L, LocalDate.of(2026, 2, 1));
    }

    private Complaint complaint(Tenant t) {
        return asSystem(() -> {
            ComplaintCategory category = categoryRepository.save(ComplaintCategory.builder()
                    .societyId(t.id()).name("Plumbing").isDefault(true).build());
            return complaintRepository.save(Complaint.builder()
                    .societyId(t.id())
                    .ticketId("IT-" + UUID.randomUUID().toString().substring(0, 8))
                    .residentId(t.resident().getId())
                    .aptCode(t.resident().getAptCode())
                    .flatId(t.flat().getId())
                    .categoryId(category.getId())
                    .title("Leak")
                    .description("Kitchen tap leaks")
                    .status("OPEN")
                    .build());
        });
    }

    private Poll poll(Tenant t) {
        Poll p = new Poll();
        p.setSocietyId(t.id());
        p.setTitle("Paint the gate?");
        p.setCreatedBy(t.admin().getId());
        return asSystem(() -> pollRepository.save(p));
    }

    private DeviceToken deviceToken(Tenant t) {
        return asSystem(() -> deviceTokenRepository.save(DeviceToken.builder()
                .societyId(t.id())
                .userId(t.resident().getId())
                .userType("RESIDENT")
                .token("tok-" + UUID.randomUUID())
                .platform("ANDROID")
                .build()));
    }
}
