package com.apartmentledger.auth;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Flat numbers per block, vacancy when people leave, and who runs the society after its SUPER_ADMIN leaves. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class FlatRulesIT extends PostgresRedisIT {

    private static final String FLATS = "/api/v1/admin/flats";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private FlatRepository flats;
    @Autowired private ResidentRepository residents;
    @Autowired private AdminRepository admins;
    @Autowired private PasswordEncoder passwords;

    private Tenant t;

    @BeforeEach
    void setUp() {
        t = fixtures.tenant(); // one flat: block A, number 101
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String body) throws Exception {
        String token = jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("ADMIN"), "ADMIN", null);
        return mockMvc.perform(request.header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String flatStatus() {
        return asSystem(() -> flats.findById(t.flat().getId()).orElseThrow().getStatus());
    }

    private Resident addResident(String status) {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        return asSystem(() -> residents.save(Resident.builder().societyId(t.id()).flatId(t.flat().getId())
                .aptCode("X" + tag).fullName("Second").email(tag + "@it.test").mobile("9" + (100000000 + Math.abs(tag.hashCode() % 800000000)))
                .ownershipType("TENANT").moveInDate(LocalDate.now()).passwordHash("hash").status(status).build()));
    }

    private ResultActions deactivate(UUID resident) throws Exception {
        return call(put(FLATS + "/" + t.flat().getId() + "/residents/" + resident + "/deactivate"), "").andExpect(status().isNoContent());
    }

    @Test
    void twoBlocksCanHaveTheSameNumber_oneBlockCannot() throws Exception {
        call(post(FLATS), "{\"flatNumber\":\"101\",\"block\":\"B\"}").andExpect(status().is2xxSuccessful());
        call(post(FLATS), "{\"flatNumber\":\"101\"}").andExpect(status().is2xxSuccessful());
        call(post(FLATS), "{\"flatNumber\":\"101\",\"block\":\"\"}").andExpect(status().isConflict());
        call(post(FLATS), "{\"flatNumber\":\"101\",\"block\":\"a\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Flat '101' already exists in block a"));
    }

    @Test
    void movingAFlatIntoABlockThatHasItsNumberIsRefused_savingItUnchangedIsNot() throws Exception {
        call(post(FLATS), "{\"flatNumber\":\"101\",\"block\":\"B\"}").andExpect(status().is2xxSuccessful());
        String own = FLATS + "/" + t.flat().getId();
        call(put(own), "{\"block\":\"B\",\"status\":\"OCCUPIED\"}").andExpect(status().isConflict());
        call(put(own), "{\"block\":\"A\",\"floor\":2,\"status\":\"OCCUPIED\"}").andExpect(status().isOk());
    }

    @Test
    void textLongerThanItsColumnIsABadRequest() throws Exception {
        call(post(FLATS), "{\"flatNumber\":\"" + "1".repeat(21) + "\"}").andExpect(status().isBadRequest());
        call(post(FLATS), "{\"flatNumber\":\"7\",\"block\":\"" + "B".repeat(11) + "\"}").andExpect(status().isBadRequest());
    }

    @Test
    void aFlatIsVacantOnceItsLastActiveResidentLeaves() throws Exception {
        Resident second = addResident("ACTIVE");
        deactivate(t.resident().getId());
        assertEquals("OCCUPIED", flatStatus());
        deactivate(second.getId());
        assertEquals("VACANT", flatStatus());
    }

    @Test
    void theLongestServingAdminTakesOverWhenTheOnlySuperAdminDeletesTheirAccount() throws Exception {
        Admin founder = asSystem(() -> {
            Admin a = admins.save(Admin.builder().societyId(t.id()).fullName("Founder").email(UUID.randomUUID() + "@it.test")
                    .mobile("9000000001").passwordHash(passwords.encode("pw")).role("SUPER_ADMIN").status("ACTIVE").build());
            admins.save(Admin.builder().societyId(t.id()).fullName("Aaa newest").email(UUID.randomUUID() + "@it.test")
                    .mobile("9000000002").passwordHash("x").role("ADMIN").status("ACTIVE").build());
            return a;
        });
        String token = jwtService.generateAccessToken(founder.getId(), t.id(), List.of("SUPER_ADMIN"), "ADMIN", null);

        mockMvc.perform(post("/api/v1/auth/delete-account").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"pw\"}")).andExpect(status().is2xxSuccessful());

        List<UUID> supers = asSystem(() -> admins.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(
                t.id(), "ACTIVE", List.of("SUPER_ADMIN"))).stream().map(Admin::getId).toList();
        assertEquals(List.of(t.admin().getId()), supers);
    }
}
