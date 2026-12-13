package com.apartmentledger.accounting.controller;

import com.apartmentledger.common.audit.AuditLogController;
import com.apartmentledger.common.audit.AuditLogRepository;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.config.security.JwtAuthFilter;
import com.apartmentledger.config.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuditLogController.class)
@AutoConfigureMockMvc(addFilters = false)
public class AuditLogTenantIsolationIT {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AuditLogRepository auditLogRepository;
    @MockBean
    private JwtService jwtService;
    @MockBean
    private JwtAuthFilter jwtAuthFilter;

    @Test
    void testAuditLog_AdminCannotReadOtherSocietyDataViaParam() throws Exception {
        UUID societyA = UUID.randomUUID();
        UUID adminA = UUID.randomUUID();
        UUID societyB = UUID.randomUUID();

        ApartmentLedgerPrincipal principal = new ApartmentLedgerPrincipal(adminA, societyA, "ADMIN", "ADMIN");
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        SecurityContextHolder.getContext().setAuthentication(auth);

        when(auditLogRepository.findAll(org.mockito.ArgumentMatchers.<org.springframework.data.jpa.domain.Specification<com.apartmentledger.common.audit.AuditLog>>any(),
                org.mockito.ArgumentMatchers.any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(org.springframework.data.domain.Page.empty());

        // Token for society A attempting to read society B's audit log via path variable -> 403 Forbidden
        mockMvc.perform(get("/api/v1/admin/audit/" + societyB)
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());

        // Token for society A reading society A's audit log -> 200 OK
        mockMvc.perform(get("/api/v1/admin/audit/" + societyA)
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        // Token for society A reading without path param -> 200 OK
        mockMvc.perform(get("/api/v1/admin/audit")
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
    }
}
