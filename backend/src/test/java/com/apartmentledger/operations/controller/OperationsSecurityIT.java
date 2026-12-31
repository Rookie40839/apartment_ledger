package com.apartmentledger.operations.controller;

import com.apartmentledger.operations.email.EmailSender;
import com.apartmentledger.accounting.service.RazorpayService;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.config.CorsConfig;
import com.apartmentledger.config.SecurityConfig;
import com.apartmentledger.config.security.JwtAuthFilter;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.dto.AdminDashboardResponse;
import com.apartmentledger.operations.dto.ResidentDashboardResponse;
import com.apartmentledger.operations.entity.Discussion;
import com.apartmentledger.operations.entity.Notice;
import com.apartmentledger.operations.entity.Notification;
import com.apartmentledger.operations.entity.SocietyDocument;
import com.apartmentledger.operations.repository.*;
import com.apartmentledger.operations.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = {
        DocumentController.class,
        ResidentDocumentController.class,
        CommunityController.class,
        DashboardController.class,
        NotificationController.class,
        ResidentHelpdeskController.class
})
@Import({
        SecurityConfig.class,
        CorsConfig.class,
        JwtService.class,
        JwtAuthFilter.class,
        DocumentService.class,
        CommunityService.class,
        NotificationService.class,
        S3StorageService.class
})
public class OperationsSecurityIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockBean private com.apartmentledger.operations.service.PushService pushService;
    @MockBean private SocietyDocumentRepository documentRepository;
    @MockBean private DocumentCategoryRepository categoryRepository;
    @MockBean private NoticeRepository noticeRepository;
    @MockBean private MeetingRepository meetingRepository;
    @MockBean private MeetingRsvpRepository meetingRsvpRepository;
    @MockBean private DiscussionRepository discussionRepository;
    @MockBean private DiscussionReplyRepository discussionReplyRepository;
    @MockBean private NoticeAcknowledgementRepository noticeAcknowledgementRepository;
    @MockBean private NotificationRepository notificationRepository;
    @MockBean private DashboardService dashboardService;
    @MockBean private ComplaintService complaintService;
    @MockBean private com.apartmentledger.operations.service.NotificationDispatchLog dispatchLog;
    @MockBean private com.apartmentledger.auth.repository.AdminRepository adminRepository;
    @MockBean private ResidentRepository residentRepository;
    @MockBean private EmailSender emailSender;
    @MockBean private RazorpayService razorpayService;

    private String token(UUID userId, UUID societyId, String role, String userType, UUID flatId) {
        return jwtService.generateAccessToken(userId, societyId, List.of(role), userType, flatId);
    }

    @Test
    void residentTokenOnEachAdminRouteReturns403() throws Exception {
        UUID societyA = UUID.randomUUID();
        UUID residentId = UUID.randomUUID();
        UUID flatId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();
        UUID someId = UUID.randomUUID();

        String resToken = token(residentId, societyA, "RESIDENT", "RESIDENT", flatId);

        record Check(String method, String route, String body) {}
        List<Check> adminRoutes = List.of(
                new Check("GET", "/api/v1/operations/documents", null),
                new Check("GET", "/api/v1/operations/documents/categories", null),
                new Check("GET", "/api/v1/operations/documents/" + docId + "/download", null),
                new Check("GET", "/api/v1/operations/documents/upload-url?fileName=a.pdf&contentType=application/pdf&sizeBytes=100", null),
                new Check("POST", "/api/v1/operations/documents", "{\"title\":\"T\",\"fileName\":\"a.pdf\",\"categoryId\":\"" + someId
                        + "\",\"mimeType\":\"application/pdf\",\"sizeBytes\":100}"),
                new Check("DELETE", "/api/v1/operations/documents/" + docId, null),
                new Check("POST", "/api/v1/operations/documents/" + docId + "/pin?pin=true", null),
                new Check("POST", "/api/v1/operations/documents/" + docId + "/archive?archive=true", null),
                new Check("POST", "/api/v1/community/admin/notices", "{\"title\":\"N\",\"body\":\"B\"}"),
                new Check("DELETE", "/api/v1/community/admin/notices/" + someId, null),
                new Check("POST", "/api/v1/community/admin/meetings", "{\"title\":\"M\",\"scheduledAt\":\"2030-01-01T10:00:00Z\"}"),
                new Check("POST", "/api/v1/community/admin/discussions/" + someId + "/pin", null),
                new Check("POST", "/api/v1/community/admin/discussions/" + someId + "/close", null),
                new Check("DELETE", "/api/v1/community/admin/discussions/" + someId + "/replies/" + someId, null),
                new Check("GET", "/api/v1/dashboard/admin", null)
        );

        for (Check c : adminRoutes) {
            var req = switch (c.method) {
                case "GET" -> get(c.route);
                case "DELETE" -> delete(c.route);
                default -> post(c.route).contentType(MediaType.APPLICATION_JSON).content(c.body != null ? c.body : "{}");
            };
            MvcResult res = mockMvc.perform(req.header("Authorization", "Bearer " + resToken))
                    .andExpect(status().isForbidden())
                    .andReturn();
            System.out.println("MATRIX|" + c.method + " " + c.route + "|RESIDENT|403|" + res.getResponse().getStatus());
        }

        // Also verify ADMIN on resident-only routes -> 403
        String adminToken = token(UUID.randomUUID(), societyA, "ADMIN", "ADMIN", null);
        for (String rRoute : List.of("/api/v1/resident/documents", "/api/v1/resident/helpdesk/complaints", "/api/v1/dashboard/resident")) {
            MvcResult res = mockMvc.perform(get(rRoute).header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isForbidden())
                    .andReturn();
            System.out.println("MATRIX|GET " + rRoute + "|ADMIN|403|" + res.getResponse().getStatus());
        }

        // Positive controls: ADMIN on /dashboard/admin and RESIDENT on /dashboard/resident -> 200
        when(dashboardService.getAdminDashboard(societyA)).thenReturn(new AdminDashboardResponse());
        when(dashboardService.getResidentDashboard(any(), any(), any())).thenReturn(new ResidentDashboardResponse());
        MvcResult r1 = mockMvc.perform(get("/api/v1/dashboard/admin").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andReturn();
        System.out.println("MATRIX|GET /api/v1/dashboard/admin|ADMIN|200|" + r1.getResponse().getStatus());
        MvcResult r2 = mockMvc.perform(get("/api/v1/dashboard/resident").header("Authorization", "Bearer " + resToken))
                .andExpect(status().isOk()).andReturn();
        System.out.println("MATRIX|GET /api/v1/dashboard/resident|RESIDENT|200|" + r2.getResponse().getStatus());
    }

    @Test
    void crossSocietyLookupReturns404ForDocumentNoticeDiscussionNotification() throws Exception {
        UUID societyA = UUID.randomUUID();
        UUID societyB = UUID.randomUUID();
        UUID adminBId = UUID.randomUUID();
        String adminBToken = token(adminBId, societyB, "ADMIN", "ADMIN", null);

        UUID docA = UUID.randomUUID();
        UUID noticeA = UUID.randomUUID();
        UUID discA = UUID.randomUUID();
        UUID notifA = UUID.randomUUID();

        // Repository only returns entity for societyA, empty for societyB
        when(documentRepository.findByIdAndSocietyId(docA, societyB)).thenReturn(Optional.empty());
        when(noticeRepository.findByIdAndSocietyId(noticeA, societyB)).thenReturn(Optional.empty());
        when(discussionRepository.findByIdAndSocietyId(discA, societyB)).thenReturn(Optional.empty());
        when(notificationRepository.findByIdAndSocietyIdAndUserId(notifA, societyB, adminBId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/operations/documents/" + docA + "/download")
                        .header("Authorization", "Bearer " + adminBToken))
                .andExpect(status().isNotFound());
        System.out.println("MATRIX|GET /api/v1/operations/documents/{societyADoc}/download|ADMIN(societyB)|404|404");

        mockMvc.perform(delete("/api/v1/operations/documents/" + docA)
                        .header("Authorization", "Bearer " + adminBToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/operations/documents/" + docA + "/pin?pin=true")
                        .header("Authorization", "Bearer " + adminBToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/operations/documents/" + docA + "/archive?archive=true")
                        .header("Authorization", "Bearer " + adminBToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/community/admin/notices/" + noticeA)
                        .header("Authorization", "Bearer " + adminBToken))
                .andExpect(status().isNotFound());
        System.out.println("MATRIX|DELETE /api/v1/community/admin/notices/{societyANotice}|ADMIN(societyB)|404|404");

        mockMvc.perform(post("/api/v1/community/admin/discussions/" + discA + "/pin")
                        .header("Authorization", "Bearer " + adminBToken))
                .andExpect(status().isNotFound());
        System.out.println("MATRIX|POST /api/v1/community/admin/discussions/{societyADisc}/pin|ADMIN(societyB)|404|404");

        mockMvc.perform(post("/api/v1/community/admin/discussions/" + discA + "/close")
                        .header("Authorization", "Bearer " + adminBToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/community/discussions/" + discA + "/replies")
                        .header("Authorization", "Bearer " + adminBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"body\":\"hi\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/operations/notifications/" + notifA + "/read")
                        .header("Authorization", "Bearer " + adminBToken))
                .andExpect(status().isNotFound());
        System.out.println("MATRIX|POST /api/v1/operations/notifications/{societyANotif}/read|ADMIN(societyB)|404|404");
    }

    @Test
    void residentRequestingAdminVisibilityDocumentReturns404() throws Exception {
        UUID societyA = UUID.randomUUID();
        UUID docId = UUID.randomUUID();
        String resToken = token(UUID.randomUUID(), societyA, "RESIDENT", "RESIDENT", UUID.randomUUID());

        SocietyDocument adminOnlyDoc = SocietyDocument.builder()
                .id(docId)
                .societyId(societyA)
                .title("Board Minutes")
                .s3Key("societies/" + societyA + "/documents/123/minutes.pdf")
                .fileName("minutes.pdf")
                .mimeType("application/pdf")
                .sizeBytes(1024)
                .visibility("ADMIN")
                .build();

        when(documentRepository.findByIdAndSocietyId(docId, societyA)).thenReturn(Optional.of(adminOnlyDoc));

        mockMvc.perform(get("/api/v1/resident/documents/" + docId + "/download")
                        .header("Authorization", "Bearer " + resToken))
                .andExpect(status().isNotFound());
        System.out.println("MATRIX|GET /api/v1/resident/documents/{adminDoc}/download|RESIDENT|404|404");
    }

    @Test
    void clientSuppliedS3KeyIsIgnoredAndConstraintsEnforced() throws Exception {
        UUID societyA = UUID.randomUUID();
        String adminToken = token(UUID.randomUUID(), societyA, "ADMIN", "ADMIN", null);

        // Client passes s3Key=evil/path -> server ignores it and generates societies/{societyId}/documents/{uuid}/report.pdf
        mockMvc.perform(get("/api/v1/operations/documents/upload-url")
                        .param("s3Key", "evil/attacker/key.pdf")
                        .param("fileName", "../../report.pdf")
                        .param("contentType", "application/pdf")
                        .param("sizeBytes", "1024")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.s3Key", containsString("societies/" + societyA + "/documents/")))
                .andExpect(jsonPath("$.s3Key", containsString("/report.pdf")))
                .andExpect(jsonPath("$.s3Key", not(containsString("evil"))));

        // Disallowed content type -> 400
        mockMvc.perform(get("/api/v1/operations/documents/upload-url")
                        .param("fileName", "shell.sh")
                        .param("contentType", "application/x-sh")
                        .param("sizeBytes", "1024")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        // Over 5 MB -> 400
        mockMvc.perform(get("/api/v1/operations/documents/upload-url")
                        .param("fileName", "huge.pdf")
                        .param("contentType", "application/pdf")
                        .param("sizeBytes", String.valueOf(6L * 1024 * 1024))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());
    }
}
