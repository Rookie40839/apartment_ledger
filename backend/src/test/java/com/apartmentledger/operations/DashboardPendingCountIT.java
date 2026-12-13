package com.apartmentledger.operations;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/**
 * FT6: the admin dashboard's "Pending approvals" must equal what the approvals queue shows:
 * residents and admins in PENDING_APPROVAL. Inactive or rejected accounts are not waiting for anyone.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class DashboardPendingCountIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private ResidentRepository residentRepository;
    @Autowired private AdminRepository adminRepository;

    private Resident resident(Tenant t, String status) {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        return residentRepository.save(Resident.builder()
                .societyId(t.id()).flatId(t.flat().getId()).aptCode(t.society().getAptCodePrefix() + tag.substring(0, 3))
                .fullName("R " + tag).email("r_" + tag + "@it.test").mobile("9" + String.format("%09d", Math.abs(tag.hashCode()) % 1_000_000_000))
                .ownershipType("OWNER").moveInDate(LocalDate.now()).passwordHash("hash").status(status).build());
    }

    @Test
    void countsOnlyRegistrationsWaitingForApproval_residentsAndAdmins() throws Exception {
        Tenant t = fixtures.tenant();
        Tenant other = fixtures.tenant();
        asSystem(() -> {
            resident(t, "INACTIVE");
            resident(t, "REJECTED");
            resident(t, "PENDING_APPROVAL");
            resident(other, "PENDING_APPROVAL"); // another society's: never counted
            String tag = UUID.randomUUID().toString().substring(0, 8);
            adminRepository.save(Admin.builder().societyId(t.id()).fullName("Pending " + tag)
                    .email("pa_" + tag + "@it.test").mobile("8" + String.format("%09d", Math.abs(tag.hashCode()) % 1_000_000_000))
                    .passwordHash("hash").role("ACCOUNTANT").status("PENDING_APPROVAL").build());
        });
        String token = jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("ADMIN"), "ADMIN", null);
        mockMvc.perform(get("/api/v1/dashboard/admin").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingApprovalCount").value(2));
    }
}
