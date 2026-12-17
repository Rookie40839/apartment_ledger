package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.entity.BillingConfig;
import com.apartmentledger.accounting.repository.BillingConfigRepository;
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
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminSettingsController.class)
@AutoConfigureMockMvc(addFilters = false)
public class AdminSettingsTenantIsolationIT {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private com.apartmentledger.accounting.service.PaymentDetailsService paymentDetailsService;

    @MockBean
    private com.apartmentledger.accounting.service.BillingConfigService billingConfigService;

    @MockBean
    private BillingConfigRepository billingConfigRepository;
    @MockBean
    private JwtService jwtService;
    @MockBean
    private JwtAuthFilter jwtAuthFilter;

    @Test
    void testAdminSettings_AdminCannotReadOtherSocietyConfigViaParam() throws Exception {
        UUID societyA = UUID.randomUUID();
        UUID adminA = UUID.randomUUID();
        UUID societyB = UUID.randomUUID();

        ApartmentLedgerPrincipal principal = new ApartmentLedgerPrincipal(adminA, societyA, "ADMIN", "ADMIN");
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        SecurityContextHolder.getContext().setAuthentication(auth);

        BillingConfig configA = new BillingConfig();
        configA.setSocietyId(societyA);
        when(billingConfigRepository.findBySocietyId(societyA)).thenReturn(Optional.of(configA));

        // Token for society A attempting to read society B's settings via path variable -> 403 Forbidden
        mockMvc.perform(get("/api/v1/admin/settings/billing/" + societyB)
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());

        // Token for society A reading society A's settings -> 200 OK
        mockMvc.perform(get("/api/v1/admin/settings/billing/" + societyA)
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        // Token for society A reading without path param -> 200 OK
        mockMvc.perform(get("/api/v1/admin/settings/billing")
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
    }
}
