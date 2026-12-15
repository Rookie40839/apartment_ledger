package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentOrderRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.accounting.service.LedgerService;
import com.apartmentledger.accounting.service.PdfReceiptService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {ResidentAccountingController.class, RazorpayOrderController.class},
        properties = "app.payments.razorpay.enabled=true")
@AutoConfigureMockMvc(addFilters = false) // Disable security filters for this specific mocked test to inject context manually
public class ResidentIsolationIT {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private com.apartmentledger.accounting.service.PaymentDetailsService paymentDetailsService;

    @MockBean
    private com.apartmentledger.accounting.service.SubmittedPaymentService submittedPaymentService;

    @MockBean
    private BillRepository billRepository;

    @MockBean
    private PaymentOrderRepository paymentOrderRepository;

    @MockBean
    private PaymentRepository paymentRepository;

    @MockBean
    private LedgerService ledgerService;

    @MockBean
    private PdfReceiptService pdfReceiptService;

    @MockBean
    private com.apartmentledger.accounting.service.AdvanceService advanceService;

    @MockBean
    private ResidentRepository residentRepository;

    @MockBean
    private RazorpayService razorpayService;

    @MockBean
    private JwtService jwtService;

    @MockBean
    private JwtAuthFilter jwtAuthFilter;

    @MockBean
    private com.apartmentledger.accounting.service.ReportPdfService reportPdfService;

    @MockBean
    private com.apartmentledger.auth.repository.FlatRepository flatRepository;

    @MockBean
    private com.apartmentledger.auth.repository.SocietyRepository societyRepository;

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
        mockMvc.perform(get("/api/v1/resident/accounting/bills/flat")
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
                
        // The fix is proven if the repository is called with flatA (derived from JWT)
        verify(residentRepository).findById(residentA);
        verify(billRepository).findByFlatIdOrderByBillingMonthDesc(flatA);
    }

    @Test
    void testCreateOrder_RejectsUnpayableBillStatus() throws Exception {
        UUID societyA = UUID.randomUUID();
        UUID residentA = UUID.randomUUID();
        UUID flatA = UUID.randomUUID();

        ApartmentLedgerPrincipal principal = new ApartmentLedgerPrincipal(
                residentA, societyA, List.of("RESIDENT"), "RESIDENT", flatA);
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_RESIDENT")));
        SecurityContextHolder.getContext().setAuthentication(auth);

        Resident mockResident = new Resident();
        mockResident.setId(residentA);
        mockResident.setFlatId(flatA);
        mockResident.setSocietyId(societyA);
        when(residentRepository.findById(residentA)).thenReturn(Optional.of(mockResident));

        for (String unpayableStatus : List.of("VOID", "CANCELLED", "PAID")) {
            UUID billId = UUID.randomUUID();
            Bill bill = new Bill();
            bill.setId(billId);
            bill.setSocietyId(societyA);
            bill.setFlatId(flatA);
            bill.setTotalPaise(500000L);
            bill.setAmountPaidPaise("PAID".equals(unpayableStatus) ? 500000L : 0L);
            bill.setStatus(unpayableStatus);

            when(billRepository.findById(billId)).thenReturn(Optional.of(bill));

            mockMvc.perform(post("/api/v1/resident/accounting/payments/create-order")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"billId\":\"" + billId + "\"}"))
                    .andExpect(status().isBadRequest());
        }

        verifyNoInteractions(razorpayService);
    }
}
