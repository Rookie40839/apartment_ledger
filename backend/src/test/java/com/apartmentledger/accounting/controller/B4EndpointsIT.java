package com.apartmentledger.accounting.controller;

import com.apartmentledger.config.rls.TestScopes;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.entity.InviteToken;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.InviteTokenRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.common.HashUtils;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.entity.Complaint;
import com.apartmentledger.operations.entity.ComplaintCategory;
import com.apartmentledger.operations.entity.Meeting;
import com.apartmentledger.operations.entity.Notice;
import com.apartmentledger.operations.repository.ComplaintCategoryRepository;
import com.apartmentledger.operations.repository.ComplaintRepository;
import com.apartmentledger.operations.repository.MeetingRepository;
import com.apartmentledger.operations.repository.NoticeRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
public class B4EndpointsIT extends com.apartmentledger.support.PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private SocietyRepository societyRepository;
    @Autowired private AdminRepository adminRepository;
    @Autowired private FlatRepository flatRepository;
    @Autowired private ResidentRepository residentRepository;
    @Autowired private BillRepository billRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private ComplaintCategoryRepository complaintCategoryRepository;
    @Autowired private ComplaintRepository complaintRepository;
    @Autowired private NoticeRepository noticeRepository;
    @Autowired private MeetingRepository meetingRepository;
    @Autowired private InviteTokenRepository inviteTokenRepository;

    private Society createSociety(String prefix) {
        return TestScopes.asSystem(() -> societyRepository.save(Society.builder()
                .name("Society " + prefix)
                .aptCodePrefix(prefix)
                .lastAptCodeSeq(0L)
                .lastTicketSeq(0)
                .addressStreet("1 St")
                .addressCity("Bengaluru")
                .addressState("KA")
                .addressPin("560001")
                .lat(new BigDecimal("12.9716000"))
                .lng(new BigDecimal("77.5946000"))
                .locationAccuracyM(10)
                .flatCountApprox(1)
                .status("ACTIVE")
                .build()));
    }

    @Test
    void crossTenantAndOwnershipChecksReturn403AndNewEndpointsWork() throws Exception {
        String pA = UUID.randomUUID().toString().replace("-", "").substring(0, 3).toUpperCase();
        String pB = UUID.randomUUID().toString().replace("-", "").substring(0, 3).toUpperCase();
        Society socA = createSociety(pA);
        Society socB = createSociety(pB);

        Flat flatA1 = TestScopes.asSystem(() -> flatRepository.save(Flat.builder().societyId(socA.getId()).flatNumber("A-101").block("A").floor(1).status("OCCUPIED").build()));
        Flat flatA2 = TestScopes.asSystem(() -> flatRepository.save(Flat.builder().societyId(socA.getId()).flatNumber("A-102").block("A").floor(1).status("OCCUPIED").build()));
        Flat flatB1 = TestScopes.asSystem(() -> flatRepository.save(Flat.builder().societyId(socB.getId()).flatNumber("B-101").block("B").floor(1).status("OCCUPIED").build()));

        Resident resA1 = TestScopes.asSystem(() -> residentRepository.save(Resident.builder()
                .societyId(socA.getId()).flatId(flatA1.getId()).aptCode(pA + "001")
                .fullName("Res A1").email("a1_" + pA + "@test.com").mobile("9000000001")
                .ownershipType("OWNER").moveInDate(LocalDate.now())
                .passwordHash("hash").status("ACTIVE").build()));

        Admin adminA = TestScopes.asSystem(() -> adminRepository.save(Admin.builder()
                .societyId(socA.getId()).fullName("Admin A").email("admin_" + pA + "@test.com")
                .mobile("9000000000").passwordHash("hash").role("ADMIN").status("ACTIVE").build()));

        String adminAToken = jwtService.generateAccessToken(adminA.getId(), socA.getId(), List.of("ADMIN"), "ADMIN", null);
        String adminBToken = jwtService.generateAccessToken(UUID.randomUUID(), socB.getId(), List.of("ADMIN"), "ADMIN", null);
        String resA1Token = jwtService.generateAccessToken(resA1.getId(), socA.getId(), List.of("RESIDENT"), "RESIDENT", flatA1.getId());
        String resA2Token = jwtService.generateAccessToken(UUID.randomUUID(), socA.getId(), List.of("RESIDENT"), "RESIDENT", flatA2.getId());

        // 1. Flat ledger cross-tenant: row-level security hides the other society's flat entirely,
        // so it is a 404 (does not even confirm the id exists), not the controller's 403 branch.
        mockMvc.perform(get("/api/v1/admin/accounting/ledger/flat/" + flatB1.getId())
                        .header("Authorization", "Bearer " + adminAToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/admin/accounting/ledger/flat/" + flatA1.getId())
                        .header("Authorization", "Bearer " + adminAToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/resident/accounting/ledger")
                        .header("Authorization", "Bearer " + resA1Token))
                .andExpect(status().isOk());

        // 2. Payment receipt PDF & ownership 403
        Bill billA1 = new Bill();
        billA1.setSocietyId(socA.getId());
        billA1.setFlatId(flatA1.getId());
        billA1.setAptCode(pA + "001");
        billA1.setBillingMonth(LocalDate.of(2028, 1, 1));
        billA1.setBaseAmountPaise(350000L);
        billA1.setTotalPaise(350000L);
        billA1.setDueDate(LocalDate.of(2020, 1, 1)); // overdue for dashboard paise check
        billA1.setCreatedBy(adminA.getId());
        final Bill unsavedBill = billA1;
        billA1 = TestScopes.asSystem(() -> billRepository.save(unsavedBill));

        Payment payA1 = new Payment();
        payA1.setSocietyId(socA.getId());
        payA1.setBillId(billA1.getId());
        payA1.setFlatId(flatA1.getId());
        payA1.setAptCode(pA + "001");
        payA1.setAmountPaise(350000L);
        payA1.setPaymentMethod("CASH");
        payA1.setPaymentDate(LocalDate.now());
        payA1.setStatus("CONFIRMED");
        final Payment unsavedPayment = payA1;
        payA1 = TestScopes.asSystem(() -> paymentRepository.save(unsavedPayment));

        // Resident A1 can download own receipt PDF
        mockMvc.perform(get("/api/v1/resident/accounting/payments/" + payA1.getId() + "/receipt")
                        .header("Authorization", "Bearer " + resA1Token))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF));

        // Resident A2 (different flat) -> 403
        mockMvc.perform(get("/api/v1/resident/accounting/payments/" + payA1.getId() + "/receipt")
                        .header("Authorization", "Bearer " + resA2Token))
                .andExpect(status().isForbidden());

        // Admin B (different society) -> 403
        mockMvc.perform(get("/api/v1/admin/accounting/payments/" + payA1.getId() + "/receipt")
                        .header("Authorization", "Bearer " + adminBToken))
                .andExpect(status().isNotFound()); // other society: hidden by RLS

        // 3. Dashboard DTOs return integer paise (350000)
        mockMvc.perform(get("/api/v1/dashboard/resident")
                        .header("Authorization", "Bearer " + resA1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUnpaidAmount").value(350000));
        mockMvc.perform(get("/api/v1/dashboard/admin")
                        .header("Authorization", "Bearer " + adminAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOverdueAmount").value(350000));

        // 4. Helpdesk categories, DTO create with attachments, ownership 403
        ComplaintCategory catA = TestScopes.asSystem(() -> complaintCategoryRepository.save(ComplaintCategory.builder()
                .societyId(socA.getId()).name("Plumbing").isDefault(true).build()));

        mockMvc.perform(get("/api/v1/resident/helpdesk/categories")
                        .header("Authorization", "Bearer " + resA1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Plumbing"));

        String uploadResp = mockMvc.perform(get("/api/v1/resident/helpdesk/attachments/upload-url")
                        .param("fileName", "leak.png")
                        .param("contentType", "image/png")
                        .param("sizeBytes", "1024")
                        .header("Authorization", "Bearer " + resA1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.s3Key", containsString("societies/" + socA.getId() + "/helpdesk/")))
                .andReturn().getResponse().getContentAsString();
        String s3Key = new org.json.JSONObject(uploadResp).getString("s3Key");

        String compResp = mockMvc.perform(post("/api/v1/resident/helpdesk/complaints")
                        .header("Authorization", "Bearer " + resA1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":\"" + catA.getId() + "\",\"title\":\"Pipe leak\",\"description\":\"Kitchen\",\"attachmentKeys\":[\"" + s3Key + "\"]}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String compId = new org.json.JSONObject(compResp).getString("id");

        // Owner & Admin A can read attachments; Resident A2 & Admin B get 403
        mockMvc.perform(get("/api/v1/resident/helpdesk/complaints/" + compId + "/attachments")
                        .header("Authorization", "Bearer " + resA1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fileName").value("leak.png"));
        mockMvc.perform(get("/api/v1/admin/helpdesk/complaints/" + compId + "/attachments")
                        .header("Authorization", "Bearer " + adminAToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/resident/helpdesk/complaints/" + compId + "/attachments")
                        .header("Authorization", "Bearer " + resA2Token))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/helpdesk/complaints/" + compId + "/attachments")
                        .header("Authorization", "Bearer " + adminBToken))
                .andExpect(status().isNotFound()); // other society: hidden by RLS

        // 5. Notifications paged & mark-all-read
        mockMvc.perform(get("/api/v1/operations/notifications?page=0&size=10")
                        .header("Authorization", "Bearer " + resA1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").isNumber());
        mockMvc.perform(post("/api/v1/operations/notifications/mark-all-read")
                        .header("Authorization", "Bearer " + resA1Token))
                .andExpect(status().isOk());

        // 6. Notice acknowledge + admin count & Meeting RSVP summary
        Notice noticeA = TestScopes.asSystem(() -> noticeRepository.save(Notice.builder()
                .societyId(socA.getId()).title("Water shutoff").body("10am-12pm")
                .postedBy(adminA.getId()).isUrgent(false).isArchived(false).build()));
        mockMvc.perform(post("/api/v1/community/notices/" + noticeA.getId() + "/acknowledge")
                        .header("Authorization", "Bearer " + resA1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledgementCount").value(1));
        mockMvc.perform(get("/api/v1/community/admin/notices/" + noticeA.getId() + "/acknowledgements")
                        .header("Authorization", "Bearer " + adminAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledgementCount").value(1));
        mockMvc.perform(get("/api/v1/community/admin/notices/" + noticeA.getId() + "/acknowledgements")
                        .header("Authorization", "Bearer " + resA1Token))
                .andExpect(status().isForbidden());

        Meeting meetingA = TestScopes.asSystem(() -> meetingRepository.save(Meeting.builder()
                .societyId(socA.getId()).title("AGM").scheduledAt(OffsetDateTime.now().plusDays(5))
                .venue("Clubhouse").scheduledBy(adminA.getId()).build()));
        mockMvc.perform(post("/api/v1/community/resident/meetings/" + meetingA.getId() + "/rsvp")
                        .header("Authorization", "Bearer " + resA1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"response\":\"ATTENDING\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/community/admin/meetings/" + meetingA.getId() + "/rsvp-summary")
                        .header("Authorization", "Bearer " + adminAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attending").value(1));

        // 7. Public invite/{token}/info
        String rawToken = "inv-" + UUID.randomUUID();
        TestScopes.asSystem(() -> inviteTokenRepository.save(InviteToken.builder()
                .societyId(socA.getId()).flatId(flatA1.getId()).targetRole("RESIDENT")
                .preAssignedAptCode(pA + "002").email("secret@test.com")
                .tokenHash(HashUtils.sha256(rawToken))
                .expiresAt(Instant.now().plus(1, ChronoUnit.DAYS)).used(false).build()));

        mockMvc.perform(get("/api/v1/invite/" + rawToken + "/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.societyName").value("Society " + pA))
                .andExpect(jsonPath("$.flatNumber").value("A-101"))
                .andExpect(jsonPath("$.role").value("RESIDENT"))
                .andExpect(jsonPath("$.email").doesNotExist());
    }
}
