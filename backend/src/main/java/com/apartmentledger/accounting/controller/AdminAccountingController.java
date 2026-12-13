package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.dto.AdvanceBalanceDto;
import com.apartmentledger.accounting.dto.AdvanceRefundRequest;
import com.apartmentledger.accounting.dto.BalanceSheetResponse;
import com.apartmentledger.accounting.service.AdvanceService;
import jakarta.validation.Valid;
import com.apartmentledger.accounting.dto.CollectionReportResponse;
import com.apartmentledger.accounting.dto.FlatLedgerEntryDto;
import com.apartmentledger.accounting.dto.GenerateBillsResponse;
import com.apartmentledger.accounting.dto.ProfitAndLossResponse;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.service.PdfReceiptService;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import org.springframework.format.annotation.DateTimeFormat;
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
import com.apartmentledger.auth.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

import com.apartmentledger.config.security.SecurityUtils;

// Baseline: any admin-tier role (including read-only AUDITOR) may hit this controller.
// Individual mutating endpoints below narrow this further to exclude AUDITOR.
@RestController
@RequestMapping(value = "/api/v1/admin/accounting", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'AUDITOR')")
public class AdminAccountingController {

    private final BillingService billingService;
    private final PaymentService paymentService;
    private final LedgerService ledgerService;
    private final AdvanceService advanceService;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final BillRepository billRepository;
    private final PaymentRepository paymentRepository;
    private final ExpenseService expenseService;
    private final ExpenseCategoryRepository expenseCategoryRepository;
    private final ManualJournalService manualJournalService;
    private final ReportService reportService;
    private final ExcelExportService excelExportService;
    private final PdfReceiptService pdfReceiptService;
    private final FlatRepository flatRepository;
    private final AccountingScheduler accountingScheduler;
    private final RecurringExpenseTemplateRepository recurringTemplateRepository;
    private final RecurringExpenseService recurringExpenseService;
    private final AuthService authService; // Assuming we can get currentUser

    @PostMapping("/bills/generate")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<GenerateBillsResponse> generateBills(@AuthenticationPrincipal ApartmentLedgerPrincipal principal, 
                                                               @RequestBody GenerateBillsRequest request) {
        SecurityUtils.validateSocietyAccess(principal, request.getSocietyId());
        request.setSocietyId(principal.societyId());
        return ResponseEntity.ok(billingService.generateBills(request, principal.userId()));
    }

    @GetMapping("/bills")
    public ResponseEntity<List<Bill>> getBills(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                               @RequestParam(required = false) UUID societyId) {
        SecurityUtils.validateSocietyAccess(principal, societyId);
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
        SecurityUtils.validateSocietyAccess(principal, request.getSocietyId());
        request.setSocietyId(principal.societyId());
        Payment payment = paymentService.recordOfflinePayment(request, principal.userId());
        return ResponseEntity.ok(payment);
    }
    
    // FLAGGED PAYMENT REVIEW (offline payments held back as possible duplicates)
    @GetMapping("/payments/flagged")
    public ResponseEntity<List<Payment>> listFlaggedPayments(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(paymentService.listFlagged(principal.societyId()));
    }

    @PostMapping("/payments/{id}/confirm")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<Payment> confirmFlaggedPayment(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                         @PathVariable UUID id) {
        return ResponseEntity.ok(paymentService.confirmFlagged(principal.societyId(), id, principal.userId()));
    }

    @PostMapping("/payments/{id}/reject")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<Payment> rejectFlaggedPayment(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                        @PathVariable UUID id,
                                                        @RequestBody(required = false) java.util.Map<String, String> body) {
        String note = body == null ? null : body.get("note");
        return ResponseEntity.ok(paymentService.rejectFlagged(principal.societyId(), id, note, principal.userId()));
    }

    @GetMapping("/payments")
    public ResponseEntity<List<Payment>> getPayments(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                     @RequestParam(required = false) UUID societyId) {
        SecurityUtils.validateSocietyAccess(principal, societyId);
        return ResponseEntity.ok(paymentRepository.findBySocietyIdOrderByPaymentDateDesc(principal.societyId()));
    }

    @GetMapping(value = "/payments/{id}/receipt", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> getPaymentReceipt(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                    @PathVariable UUID id) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
        if (!payment.getSocietyId().equals(principal.societyId())) {
            throw new ForbiddenException("Payment does not belong to your society");
        }
        Bill bill = billRepository.findById(payment.getBillId()).orElse(null);
        byte[] pdf = pdfReceiptService.generateReceipt(payment, bill);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDispositionFormData("inline", "receipt-" + id + ".pdf");
        return ResponseEntity.ok().headers(headers).body(pdf);
    }

    @GetMapping("/ledger/flat/{flatId}")
    public ResponseEntity<List<FlatLedgerEntryDto>> getFlatLedger(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                                  @PathVariable UUID flatId) {
        Flat flat = flatRepository.findById(flatId)
                .orElseThrow(() -> new ResourceNotFoundException("Flat not found"));
        if (!flat.getSocietyId().equals(principal.societyId())) {
            throw new ForbiddenException("Flat does not belong to your society");
        }
        return ResponseEntity.ok(ledgerService.getFlatLedger(principal.societyId(), flatId));
    }

    // ADVANCES (resident credit held by the society)
    @GetMapping("/advances")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<List<AdvanceBalanceDto>> listAdvances(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(advanceService.listPositiveBalances(principal.societyId()));
    }

    // Records a refund the committee already paid out; it does not move money.
    @PostMapping("/advances/refund")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<Void> refundAdvance(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                              @Valid @RequestBody AdvanceRefundRequest request) {
        advanceService.recordRefund(principal.societyId(), request.getFlatId(), request.getAmountPaise(),
                request.getNote(), principal.userId());
        return ResponseEntity.ok().build();
    }

    @GetMapping("/ledger/trial-balance")
    public ResponseEntity<TrialBalanceResponse> getTrialBalance(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                                @RequestParam(required = false) UUID societyId) {
        SecurityUtils.validateSocietyAccess(principal, societyId);
        TrialBalanceResponse response = ledgerService.generateTrialBalance(principal.societyId());
        return ResponseEntity.ok(response);
    }

    @GetMapping(value = "/ledger/export", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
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
        return ResponseEntity.ok(expenseService.withBudgetUsage(categories));
    }

    public record ExpenseBudgetRequest(Long monthlyBudgetPaise) {}

    @PutMapping("/expenses/categories/{categoryId}/budget")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<ExpenseCategory> setExpenseBudget(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                            @PathVariable UUID categoryId,
                                                            @RequestBody ExpenseBudgetRequest request) {
        return ResponseEntity.ok(expenseService.setMonthlyBudget(principal.societyId(), categoryId, request.monthlyBudgetPaise()));
    }

    // SPECIAL CHARGES (MB-004)
    @PostMapping("/bills/special")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<Bill> createSpecialCharge(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                    @jakarta.validation.Valid @RequestBody com.apartmentledger.accounting.dto.SpecialChargeRequest request) {
        return ResponseEntity.ok(billingService.createSpecialCharge(principal.societyId(), request, principal.userId()));
    }

    // EXPENSES
    @PostMapping("/expenses")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<Expense> recordExpense(@AuthenticationPrincipal ApartmentLedgerPrincipal principal, @RequestBody ExpenseRequest request) {
        SecurityUtils.validateSocietyAccess(principal, request.getSocietyId());
        request.setSocietyId(principal.societyId());
        return ResponseEntity.ok(expenseService.recordExpense(request, principal.userId()));
    }

    @GetMapping("/expenses/invoice-upload-url")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<java.util.Map<String, String>> getInvoiceUploadUrl(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @RequestParam String fileName, @RequestParam String contentType, @RequestParam long sizeBytes) {
        return ResponseEntity.ok(expenseService.getInvoiceUploadUrl(principal.societyId(), fileName, contentType, sizeBytes));
    }

    @GetMapping("/expenses/{expenseId}/invoice-url")
    public ResponseEntity<java.util.Map<String, String>> getInvoiceDownloadUrl(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal, @PathVariable UUID expenseId) {
        return ResponseEntity.ok(java.util.Map.of("url", expenseService.getInvoiceDownloadUrl(principal.societyId(), expenseId)));
    }

    @GetMapping("/expenses")
    public ResponseEntity<List<Expense>> getExpenses(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                     @RequestParam(required = false) UUID societyId) {
        SecurityUtils.validateSocietyAccess(principal, societyId);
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
        SecurityUtils.validateSocietyAccess(principal, request.getSocietyId());
        RecurringExpenseTemplate template = new RecurringExpenseTemplate();
        template.setSocietyId(principal.societyId());
        template.setCategoryId(request.getCategoryId());
        template.setTitle(request.getTitle());
        template.setDescription(request.getDescription());
        template.setAmountPaise(request.getAmountPaise());
        template.setVendorName(request.getVendorName());
        template.setCronExpression(request.getCronExpression());
        
        CronExpression cron = CronExpression.parse(request.getCronExpression());
        // Recurring schedules are IST wall-clock times.
        template.setNextRunAt(cron.next(com.apartmentledger.common.AppTime.now()));
        
        return ResponseEntity.ok(recurringTemplateRepository.save(template));
    }

    @GetMapping("/expenses/recurring")
    public ResponseEntity<List<RecurringExpenseTemplate>> getRecurringExpenses(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                                               @RequestParam(required = false) UUID societyId) {
        SecurityUtils.validateSocietyAccess(principal, societyId);
        return ResponseEntity.ok(recurringTemplateRepository.findBySocietyIdAndActiveTrue(principal.societyId()));
    }

    @PostMapping("/scheduler/recurring-expenses")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<String> triggerRecurringExpenses(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        // Only the caller's society; the request already carries its tenant context.
        recurringExpenseService.generateRecurringExpensesForSociety(principal.societyId());
        return ResponseEntity.ok("Recurring expenses processed successfully");
    }

    // MANUAL JOURNAL
    // Read: any admin-tier role, AUDITOR included (class-level rule).
    @GetMapping("/journal")
    public ResponseEntity<List<JournalEntry>> listManualJournals(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(manualJournalService.listJournals(principal.societyId()));
    }

    @PostMapping("/journal")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<JournalEntry> recordManualJournal(@AuthenticationPrincipal ApartmentLedgerPrincipal principal, @RequestBody ManualJournalRequest request) {
        SecurityUtils.validateSocietyAccess(principal, request.getSocietyId());
        request.setSocietyId(principal.societyId());
        return ResponseEntity.ok(manualJournalService.recordManualJournal(request, principal.userId()));
    }

    // REPORTS
    @GetMapping("/reports/defaulters")
    public ResponseEntity<List<DefaulterReportResponse>> getDefaultersReport(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                                             @RequestParam(required = false) UUID societyId) {
        SecurityUtils.validateSocietyAccess(principal, societyId);
        return ResponseEntity.ok(reportService.getDefaultersReport(principal.societyId()));
    }

    @GetMapping(value = "/reports/defaulters/export", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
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
    public ResponseEntity<List<CollectionReportResponse>> getCollectionReport(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                                               @RequestParam(required = false) UUID societyId) {
        SecurityUtils.validateSocietyAccess(principal, societyId);
        return ResponseEntity.ok(reportService.getCollectionReport(principal.societyId()));
    }

    @GetMapping("/reports/pnl")
    public ResponseEntity<ProfitAndLossResponse> getProfitAndLoss(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        return ResponseEntity.ok(ledgerService.getProfitAndLoss(principal.societyId(), from, to));
    }

    @GetMapping("/reports/balance-sheet")
    public ResponseEntity<BalanceSheetResponse> getBalanceSheet(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(ledgerService.getBalanceSheet(principal.societyId()));
    }

    @GetMapping(value = "/reports/collections/export", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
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
    public ResponseEntity<String> triggerLateFees(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        // Only the caller's society; the request already carries its tenant context.
        accountingScheduler.processLateFeesForSociety(principal.societyId());
        return ResponseEntity.ok("Late fees processed successfully");
    }
}
