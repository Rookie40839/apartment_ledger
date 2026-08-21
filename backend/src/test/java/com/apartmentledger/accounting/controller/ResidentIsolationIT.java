package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.service.RazorpayService;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.ResidentRepository;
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

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ResidentAccountingController.class)
@AutoConfigureMockMvc(addFilters = false) // Disable security filters for this specific mocked test to inject context manually
public class ResidentIsolationIT {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private BillRepository billRepository;

    @MockBean
    private ResidentRepository residentRepository;

    @MockBean
    private RazorpayService razorpayService;

    @MockBean
    private JwtService jwtService;

    @MockBean
    private JwtAuthFilter jwtAuthFilter;

    @Test
    void testTenantIsolation_ResidentCannotAccessOtherResidentData() throws Exception {
        UUID societyA = UUID.randomUUID();
        UUID residentA = UUID.randomUUID();
        UUID flatA = UUID.randomUUID();

        // Simulate Spring Security Context being populated by JwtAuthFilter for Resident A
        ApartmentLedgerPrincipal principal = new ApartmentLedgerPrincipal(residentA, societyA, "RESIDENT", "FLAT-101");
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_RESIDENT")));
        SecurityContextHolder.getContext().setAuthentication(auth);

        Resident mockResident = new Resident();
        mockResident.setId(residentA);
        mockResident.setFlatId(flatA);
        mockResident.setSocietyId(societyA);

        when(residentRepository.findById(residentA)).thenReturn(Optional.of(mockResident));
        when(billRepository.findByFlatIdOrderByBillingMonthDesc(flatA)).thenReturn(Collections.emptyList());

        // Attempt to access bills
        mockMvc.perform(get("/api/resident/accounting/bills/flat")
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
                
        // The fix is proven if the repository is called with flatA (derived from JWT)
        verify(residentRepository).findById(residentA);
        verify(billRepository).findByFlatIdOrderByBillingMonthDesc(flatA);
    }
}
