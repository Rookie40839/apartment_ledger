package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.dto.CollectionReportResponse;
import com.apartmentledger.accounting.entity.LedgerEntry;
import org.springframework.security.core.context.SecurityContextHolder;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.accounting.dto.DefaulterReportResponse;
import com.apartmentledger.accounting.dto.GenerateBillsRequest;
import com.apartmentledger.accounting.dto.RecordPaymentRequest;
import com.apartmentledger.accounting.dto.TrialBalanceResponse;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.accounting.service.BillingService;
import com.apartmentledger.accounting.service.LedgerService;
import com.apartmentledger.accounting.service.PaymentService;
import com.apartmentledger.accounting.dto.ExpenseRequest;
import com.apartmentledger.accounting.dto.ManualJournalRequest;
import com.apartmentledger.accounting.dto.DefaulterReportResponse;
import com.apartmentledger.accounting.entity.Expense;
import com.apartmentledger.accounting.entity.JournalEntry;
import com.apartmentledger.accounting.service.ExpenseService;
import com.apartmentledger.accounting.service.ManualJournalService;
import com.apartmentledger.accounting.service.ReportService;
import com.apartmentledger.accounting.service.AccountingScheduler;
import com.apartmentledger.accounting.service.RecurringExpenseService;
import com.apartmentledger.accounting.service.ExcelExportService;
import com.apartmentledger.accounting.entity.RecurringExpenseTemplate;
import com.apartmentledger.accounting.repository.RecurringExpenseTemplateRepository;
import com.apartmentledger.accounting.dto.RecurringExpenseTemplateRequest;
import org.springframework.scheduling.support.CronExpression;
import java.time.ZonedDateTime;
import com.apartmentledger.auth.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/accounting")
@RequiredArgsConstructor
public class AdminAccountingController {

    private final BillingService billingService;
    private final PaymentService paymentService;
    private final LedgerService ledgerService;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final BillRepository billRepository;
    private final PaymentRepository paymentRepository;
    private final ExpenseService expenseService;
    private final ManualJournalService manualJournalService;
    private final ReportService reportService;
    private final ExcelExportService excelExportService;
    private final AccountingScheduler accountingScheduler;
    private final RecurringExpenseTemplateRepository recurringTemplateRepository;
    private final RecurringExpenseService recurringExpenseService;
    private final AuthService authService; // Assuming we can get currentUser

    @PostMapping("/bills/generate")
    public ResponseEntity<List<Bill>> generateBills(@RequestHeader("Authorization") String token, 
                                                    @RequestBody GenerateBillsRequest request) {
        // Extract Admin ID from token in a real app, hardcoding for now or passing it
        // We will just use societyId from the request for now and a dummy admin UUID
        UUID adminId = ((ApartmentLedgerPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).userId();
        List<Bill> bills = billingService.generateBills(request, adminId);
        return ResponseEntity.ok(bills);
    }

    @GetMapping("/bills/{societyId}")
    public ResponseEntity<List<Bill>> getBills(@PathVariable UUID societyId) {
        return ResponseEntity.ok(billRepository.findBySocietyIdOrderByBillingMonthDesc(societyId));
    }

    @PostMapping("/bills/{billId}/void")
    public ResponseEntity<Void> voidBill(
            @PathVariable UUID billId,
            @RequestParam String reason,
            @RequestParam UUID societyId) { // Need societyId to verify
        UUID adminId = ((ApartmentLedgerPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).userId();
        billingService.voidBill(societyId, billId, reason, adminId);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/bills/{billId}/waive-late-fee")
    public ResponseEntity<Void> waiveLateFee(
            @PathVariable UUID billId,
            @RequestParam String reason,
            @RequestParam UUID societyId) {
        UUID adminId = ((ApartmentLedgerPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).userId();
        billingService.waiveLateFee(societyId, billId, reason, adminId);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/payments/offline")
    public ResponseEntity<Payment> recordOfflinePayment(@RequestBody RecordPaymentRequest request) {
        UUID adminId = ((ApartmentLedgerPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).userId();
        Payment payment = paymentService.recordOfflinePayment(request, adminId);
        return ResponseEntity.ok(payment);
    }
    
    @GetMapping("/payments/{societyId}")
    public ResponseEntity<List<Payment>> getPayments(@PathVariable UUID societyId) {
        return ResponseEntity.ok(paymentRepository.findBySocietyIdOrderByPaymentDateDesc(societyId));
    }

    @GetMapping("/ledger/{societyId}/trial-balance")
    public ResponseEntity<TrialBalanceResponse> getTrialBalance(@PathVariable UUID societyId) {
        TrialBalanceResponse response = ledgerService.generateTrialBalance(societyId);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/ledger/{societyId}/export")
    public ResponseEntity<byte[]> exportLedger(@PathVariable UUID societyId) {
        try {
            List<LedgerEntry> entries = ledgerEntryRepository.findBySocietyIdOrderByCreatedAtDesc(societyId);
            byte[] excelContent = excelExportService.generateLedgerExcel(entries);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
            headers.setContentDispositionFormData("attachment", "ledger_report.xlsx");
            
            return ResponseEntity.ok()
                    .headers(headers)
                    .body(excelContent);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().build();
        }
    }

    // EXPENSES
    @PostMapping("/expenses")
    public ResponseEntity<Expense> recordExpense(@RequestBody ExpenseRequest request) {
        UUID adminId = ((ApartmentLedgerPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).userId();
        return ResponseEntity.ok(expenseService.recordExpense(request, adminId));
    }

    @GetMapping("/expenses/{societyId}")
    public ResponseEntity<List<Expense>> getExpenses(@PathVariable UUID societyId) {
        return ResponseEntity.ok(expenseService.getExpenses(societyId));
    }

    @DeleteMapping("/expenses/{expenseId}")
    public ResponseEntity<Void> deleteExpense(@PathVariable UUID expenseId, @RequestParam String reason) {
        UUID adminId = ((ApartmentLedgerPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).userId();
        expenseService.softDeleteExpense(expenseId, adminId, reason);
        return ResponseEntity.ok().build();
    }

    // RECURRING EXPENSES
    @PostMapping("/expenses/recurring")
    public ResponseEntity<RecurringExpenseTemplate> createRecurringExpense(@RequestBody RecurringExpenseTemplateRequest request) {
        RecurringExpenseTemplate template = new RecurringExpenseTemplate();
        template.setSocietyId(request.getSocietyId());
        template.setCategoryId(request.getCategoryId());
        template.setTitle(request.getTitle());
        template.setDescription(request.getDescription());
        template.setAmountPaise(request.getAmountPaise());
        template.setVendorName(request.getVendorName());
        template.setCronExpression(request.getCronExpression());
        
        CronExpression cron = CronExpression.parse(request.getCronExpression());
        template.setNextRunAt(cron.next(ZonedDateTime.now()));
        
        return ResponseEntity.ok(recurringTemplateRepository.save(template));
    }

    @GetMapping("/expenses/recurring/{societyId}")
    public ResponseEntity<List<RecurringExpenseTemplate>> getRecurringExpenses(@PathVariable UUID societyId) {
        return ResponseEntity.ok(recurringTemplateRepository.findBySocietyIdAndActiveTrue(societyId));
    }

    @PostMapping("/scheduler/recurring-expenses")
    public ResponseEntity<String> triggerRecurringExpenses() {
        recurringExpenseService.generateRecurringExpenses();
        return ResponseEntity.ok("Recurring expenses processed successfully");
    }

    // MANUAL JOURNAL
    @PostMapping("/journal")
    public ResponseEntity<JournalEntry> recordManualJournal(@RequestBody ManualJournalRequest request) {
        UUID adminId = ((ApartmentLedgerPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).userId();
        return ResponseEntity.ok(manualJournalService.recordManualJournal(request, adminId));
    }

    // REPORTS
    @GetMapping("/reports/defaulters/{societyId}")
    public ResponseEntity<List<DefaulterReportResponse>> getDefaultersReport(@PathVariable UUID societyId) {
        return ResponseEntity.ok(reportService.getDefaultersReport(societyId));
    }

    @GetMapping("/reports/defaulters/{societyId}/export")
    public ResponseEntity<byte[]> exportDefaultersReport(@PathVariable UUID societyId) {
        try {
            List<DefaulterReportResponse> defaulters = reportService.getDefaultersReport(societyId);
            byte[] excelContent = excelExportService.generateDefaultersListExcel(defaulters);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
            headers.setContentDispositionFormData("attachment", "defaulters_report.xlsx");
            
            return ResponseEntity.ok()
                    .headers(headers)
                    .body(excelContent);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().build();
        }
    }

    @GetMapping("/reports/collections/{societyId}")
    public ResponseEntity<List<CollectionReportResponse>> getCollectionReport(@PathVariable UUID societyId) {
        return ResponseEntity.ok(reportService.getCollectionReport(societyId));
    }

    @GetMapping("/reports/collections/{societyId}/export")
    public ResponseEntity<byte[]> exportCollectionReport(@PathVariable UUID societyId) {
        try {
            List<CollectionReportResponse> collections = reportService.getCollectionReport(societyId);
            byte[] excelContent = excelExportService.generateCollectionReportExcel(collections);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
            headers.setContentDispositionFormData("attachment", "collection_report.xlsx");
            
            return ResponseEntity.ok()
                    .headers(headers)
                    .body(excelContent);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().build();
        }
    }

    // SCHEDULER
    @PostMapping("/scheduler/late-fees")
    public ResponseEntity<String> triggerLateFees() {
        accountingScheduler.processLateFees();
        return ResponseEntity.ok("Late fees processed successfully");
    }
}
