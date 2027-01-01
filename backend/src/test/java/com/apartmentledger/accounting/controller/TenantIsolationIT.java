package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.accounting.repository.RecurringExpenseTemplateRepository;
import com.apartmentledger.accounting.service.*;
import com.apartmentledger.auth.service.AuthService;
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
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminAccountingController.class)
@AutoConfigureMockMvc(addFilters = false) // Disable security filters for this specific mocked test to inject context manually
public class TenantIsolationIT {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private com.apartmentledger.accounting.service.SubmittedPaymentService submittedPaymentService;

    @MockBean
    private com.apartmentledger.accounting.service.PaymentAuditTrail paymentAuditTrail;

    @MockBean
    private BillingService billingService;
    @MockBean
    private PaymentService paymentService;
    @MockBean
    private LedgerService ledgerService;
    @MockBean
    private LedgerEntryRepository ledgerEntryRepository;
    @MockBean
    private BillRepository billRepository;
    @MockBean
    private PaymentRepository paymentRepository;
    @MockBean
    private ExpenseService expenseService;
    @MockBean
    private com.apartmentledger.accounting.repository.ExpenseCategoryRepository expenseCategoryRepository;
    @MockBean
    private ManualJournalService manualJournalService;
    @MockBean
    private com.apartmentledger.accounting.service.BillWriteOffService billWriteOffService;
    @MockBean
    private com.apartmentledger.accounting.service.AdvanceService advanceService;
    @MockBean
    private ReportService reportService;
    @MockBean
    private ExcelExportService excelExportService;
    @MockBean
    private com.apartmentledger.accounting.service.LedgerExportService ledgerExportService;
    @MockBean
    private PdfReceiptService pdfReceiptService;
    @MockBean
    private com.apartmentledger.auth.repository.FlatRepository flatRepository;
    @MockBean
    private AccountingScheduler accountingScheduler;
    @MockBean
    private RecurringExpenseTemplateRepository recurringExpenseTemplateRepository;
    @MockBean
    private RecurringExpenseService recurringExpenseService;
    @MockBean
    private AuthService authService;
    @MockBean
    private JwtService jwtService;
    @MockBean
    private JwtAuthFilter jwtAuthFilter; // Mock the filter to avoid loading full security config
    @MockBean
    private com.apartmentledger.accounting.service.ReportPdfService reportPdfService;
    @MockBean
    private com.apartmentledger.auth.repository.SocietyRepository societyRepository;
    @MockBean
    private com.apartmentledger.accounting.repository.LateFeeWaiverRepository lateFeeWaiverRepository;

    @Test
    void testTenantIsolation_AdminCannotAccessOtherSocietyData() throws Exception {
        UUID societyA = UUID.randomUUID();
        UUID adminA = UUID.randomUUID();
        
        UUID societyB = UUID.randomUUID();

        // Simulate Spring Security Context being populated by JwtAuthFilter for Admin A
        ApartmentLedgerPrincipal principal = new ApartmentLedgerPrincipal(adminA, societyA, "ADMIN", "ADMIN");
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        SecurityContextHolder.getContext().setAuthentication(auth);

        when(billRepository.findBySocietyIdOrderByBillingMonthDesc(societyA)).thenReturn(Collections.emptyList());

        // Attempt to access bills
        mockMvc.perform(get("/api/v1/admin/accounting/bills")
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
                
        // The fix is proven if the repository is called with societyA (from JWT) instead of any other society
        verify(billRepository).findBySocietyIdOrderByBillingMonthDesc(societyA);
    }

    @Test
    void testTenantIsolation_AdminCannotAccessOtherSocietyDataViaParam() throws Exception {
        UUID societyA = UUID.randomUUID();
        UUID adminA = UUID.randomUUID();
        UUID societyB = UUID.randomUUID();

        ApartmentLedgerPrincipal principal = new ApartmentLedgerPrincipal(adminA, societyA, "ADMIN", "ADMIN");
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        SecurityContextHolder.getContext().setAuthentication(auth);

        // Attempt to access societyB data via param with token for societyA
        mockMvc.perform(get("/api/v1/admin/accounting/bills")
                .param("societyId", societyB.toString())
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
    }
}
