package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.dto.CollectionReportResponse;
import com.apartmentledger.accounting.entity.LedgerEntry;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
import com.apartmentledger.accounting.entity.Expense;
import com.apartmentledger.accounting.entity.ExpenseCategory;
import com.apartmentledger.accounting.entity.JournalEntry;
import com.apartmentledger.accounting.repository.ExpenseCategoryRepository;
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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

// Baseline: any admin-tier role (including read-only AUDITOR) may hit this controller.
// Individual mutating endpoints below narrow this further to exclude AUDITOR.
@RestController
@RequestMapping("/api/admin/accounting")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'AUDITOR')")
public class AdminAccountingController {

    private final BillingService billingService;
    private final PaymentService paymentService;
    private final LedgerService ledgerService;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final BillRepository billRepository;
    private final PaymentRepository paymentRepository;
    private final ExpenseService expenseService;
    private final ExpenseCategoryRepository expenseCategoryRepository;
    private final ManualJournalService manualJournalService;
    private final ReportService reportService;
    private final ExcelExportService excelExportService;
    private final AccountingScheduler accountingScheduler;
    private final RecurringExpenseTemplateRepository recurringTemplateRepository;
    private final RecurringExpenseService recurringExpenseService;
    private final AuthService authService; // Assuming we can get currentUser

    @PostMapping("/bills/generate")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<List<Bill>> generateBills(@AuthenticationPrincipal ApartmentLedgerPrincipal principal, 
                                                    @RequestBody GenerateBillsRequest request) {
        request.setSocietyId(principal.societyId());
        List<Bill> bills = billingService.generateBills(request, principal.userId());
        return ResponseEntity.ok(bills);
    }

    @GetMapping("/bills")
    public ResponseEntity<List<Bill>> getBills(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(billRepository.findBySocietyIdOrderByBillingMonthDesc(principal.societyId()));
    }

    @PostMapping("/bills/{billId}/void")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<Void> voidBill(
            @PathVariable UUID billId,
            @RequestParam String reason,
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) { 
        billingService.voidBill(principal.societyId(), billId, reason, principal.userId());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/bills/{billId}/waive-late-fee")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<Void> waiveLateFee(
            @PathVariable UUID billId,
            @RequestParam String reason,
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        billingService.waiveLateFee(principal.societyId(), billId, reason, principal.userId());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/payments/offline")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<Payment> recordOfflinePayment(@AuthenticationPrincipal ApartmentLedgerPrincipal principal, @RequestBody RecordPaymentRequest request) {
        request.setSocietyId(principal.societyId());
        Payment payment = paymentService.recordOfflinePayment(request, principal.userId());
        return ResponseEntity.ok(payment);
    }
    
    @GetMapping("/payments")
    public ResponseEntity<List<Payment>> getPayments(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(paymentRepository.findBySocietyIdOrderByPaymentDateDesc(principal.societyId()));
    }

    @GetMapping("/ledger/trial-balance")
    public ResponseEntity<TrialBalanceResponse> getTrialBalance(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        TrialBalanceResponse response = ledgerService.generateTrialBalance(principal.societyId());
        return ResponseEntity.ok(response);
    }

    @GetMapping("/ledger/export")
    public ResponseEntity<byte[]> exportLedger(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        try {
            List<LedgerEntry> entries = ledgerEntryRepository.findBySocietyIdOrderByCreatedAtDesc(principal.societyId());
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

    // EXPENSE CATEGORIES
    // The frontend previously hardcoded a fake categoryId that never existed for any
    // real society (no expense_categories row -> every "Add Expense" failed the FK
    // constraint). This endpoint lets it fetch the society's real categories instead;
    // RegistrationService now seeds the default set (EX-002) when a society registers.
    private static final List<String> DEFAULT_EXPENSE_CATEGORIES = List.of(
            "Security Salary", "Electricity", "Water", "Cleaning", "Repairs", "Miscellaneous");

    @GetMapping("/expenses/categories")
    public ResponseEntity<List<ExpenseCategory>> getExpenseCategories(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        List<ExpenseCategory> categories = expenseCategoryRepository.findBySocietyId(principal.societyId());
        if (categories.isEmpty()) {
            // Defensive fallback for societies registered before this fix (which never
            // got default categories seeded) so the Expenses screen isn't permanently stuck.
            for (String name : DEFAULT_EXPENSE_CATEGORIES) {
                ExpenseCategory category = new ExpenseCategory();
                category.setSocietyId(principal.societyId());
                category.setName(name);
                category.setIsDefault(true);
                expenseCategoryRepository.save(category);
            }
            categories = expenseCategoryRepository.findBySocietyId(principal.societyId());
        }
        return ResponseEntity.ok(categories);
    }

    // EXPENSES
    @PostMapping("/expenses")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<Expense> recordExpense(@AuthenticationPrincipal ApartmentLedgerPrincipal principal, @RequestBody ExpenseRequest request) {
        request.setSocietyId(principal.societyId());
        return ResponseEntity.ok(expenseService.recordExpense(request, principal.userId()));
    }

    @GetMapping("/expenses")
    public ResponseEntity<List<Expense>> getExpenses(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(expenseService.getExpenses(principal.societyId()));
    }

    @DeleteMapping("/expenses/{expenseId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<Void> deleteExpense(@PathVariable UUID expenseId, @RequestParam String reason, @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        // societyId is passed explicitly so the service can verify the expense
        // actually belongs to the caller's society before deleting it.
        expenseService.softDeleteExpense(principal.societyId(), expenseId, principal.userId(), reason);
        return ResponseEntity.ok().build();
    }

    // RECURRING EXPENSES
    @PostMapping("/expenses/recurring")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<RecurringExpenseTemplate> createRecurringExpense(@AuthenticationPrincipal ApartmentLedgerPrincipal principal, @RequestBody RecurringExpenseTemplateRequest request) {
        RecurringExpenseTemplate template = new RecurringExpenseTemplate();
        template.setSocietyId(principal.societyId());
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

    @GetMapping("/expenses/recurring")
    public ResponseEntity<List<RecurringExpenseTemplate>> getRecurringExpenses(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(recurringTemplateRepository.findBySocietyIdAndActiveTrue(principal.societyId()));
    }

    @PostMapping("/scheduler/recurring-expenses")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<String> triggerRecurringExpenses() {
        recurringExpenseService.generateRecurringExpenses();
        return ResponseEntity.ok("Recurring expenses processed successfully");
    }

    // MANUAL JOURNAL
    @PostMapping("/journal")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<JournalEntry> recordManualJournal(@AuthenticationPrincipal ApartmentLedgerPrincipal principal, @RequestBody ManualJournalRequest request) {
        request.setSocietyId(principal.societyId());
        return ResponseEntity.ok(manualJournalService.recordManualJournal(request, principal.userId()));
    }

    // REPORTS
    @GetMapping("/reports/defaulters")
    public ResponseEntity<List<DefaulterReportResponse>> getDefaultersReport(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(reportService.getDefaultersReport(principal.societyId()));
    }

    @GetMapping("/reports/defaulters/export")
    public ResponseEntity<byte[]> exportDefaultersReport(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        try {
            List<DefaulterReportResponse> defaulters = reportService.getDefaultersReport(principal.societyId());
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

    @GetMapping("/reports/collections")
    public ResponseEntity<List<CollectionReportResponse>> getCollectionReport(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(reportService.getCollectionReport(principal.societyId()));
    }

    @GetMapping("/reports/collections/export")
    public ResponseEntity<byte[]> exportCollectionReport(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        try {
            List<CollectionReportResponse> collections = reportService.getCollectionReport(principal.societyId());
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
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<String> triggerLateFees() {
        accountingScheduler.processLateFees();
        return ResponseEntity.ok("Late fees processed successfully");
    }
}
