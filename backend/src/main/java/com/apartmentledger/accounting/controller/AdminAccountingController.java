package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.dto.AdvanceBalanceDto;
import com.apartmentledger.accounting.dto.AdvanceRefundRequest;
import com.apartmentledger.accounting.dto.BalanceSheetResponse;
import com.apartmentledger.accounting.service.AdvanceService;
import jakarta.validation.Valid;
import com.apartmentledger.accounting.dto.CollectionReportResponse;
import com.apartmentledger.accounting.dto.ConfirmPaymentRequest;
import com.apartmentledger.accounting.dto.ConfirmPreviewDto;
import com.apartmentledger.accounting.dto.FlatLedgerEntryDto;
import com.apartmentledger.accounting.dto.GenerateBillsResponse;
import com.apartmentledger.accounting.dto.ProfitAndLossResponse;
import com.apartmentledger.accounting.service.PdfReceiptService;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.common.paging.Paging;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.accounting.dto.DefaulterReportResponse;
import com.apartmentledger.accounting.dto.ExpenseReportResponse;
import com.apartmentledger.accounting.service.ReportPdfService;
import com.apartmentledger.accounting.dto.GenerateBillsRequest;
import com.apartmentledger.accounting.dto.RecordPaymentRequest;
import com.apartmentledger.accounting.dto.TrialBalanceResponse;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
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
import com.apartmentledger.auth.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

import com.apartmentledger.accounting.dto.AdminPaymentDto;
import com.apartmentledger.accounting.dto.ConfirmPaymentRequest;
import com.apartmentledger.accounting.dto.ConfirmPreviewDto;
import com.apartmentledger.accounting.dto.PaymentReviewResponse;
import com.apartmentledger.accounting.service.PaymentAuditTrail;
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
    private final com.apartmentledger.accounting.service.SubmittedPaymentService submittedPaymentService;
    private final LedgerService ledgerService;
    private final AdvanceService advanceService;
    private final BillRepository billRepository;
    private final PaymentRepository paymentRepository;
    private final ExpenseService expenseService;
    private final ExpenseCategoryRepository expenseCategoryRepository;
    private final ManualJournalService manualJournalService;
    private final ReportService reportService;
    private final ExcelExportService excelExportService;
    private final com.apartmentledger.accounting.service.LedgerExportService ledgerExportService;
    private final ReportPdfService reportPdfService;
    private final com.apartmentledger.auth.repository.SocietyRepository societyRepository;
    private final PdfReceiptService pdfReceiptService;
    private final com.apartmentledger.accounting.repository.LateFeeWaiverRepository lateFeeWaiverRepository;
    private final FlatRepository flatRepository;
    private final AccountingScheduler accountingScheduler;
    private final RecurringExpenseTemplateRepository recurringTemplateRepository;
    private final RecurringExpenseService recurringExpenseService;
    private final PaymentAuditTrail paymentAuditTrail;
    private final com.apartmentledger.accounting.service.BillWriteOffService billWriteOffService;
    private final AuthService authService; // Assuming we can get currentUser

    @PostMapping("/bills/generate")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<GenerateBillsResponse> generateBills(@AuthenticationPrincipal ApartmentLedgerPrincipal principal, 
                                                               @RequestBody GenerateBillsRequest request) {
        SecurityUtils.validateSocietyAccess(principal, request.getSocietyId());
        request.setSocietyId(principal.societyId());
        return ResponseEntity.ok(billingService.generateBills(request, principal.userId()));
    }

    /** Every bill at once, for app versions from before /bills/page. */
    @GetMapping("/bills")
    public ResponseEntity<List<Bill>> getBills(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                               @RequestParam(required = false) UUID societyId) {
        SecurityUtils.validateSocietyAccess(principal, societyId);
        Paging.requireUnpagedSize(billRepository.countBySocietyId(principal.societyId()));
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

    /** W4: give up on what a bill still owes, or part of it. A committee decision, so not for ACCOUNTANT. */
    @PostMapping("/bills/{billId}/write-off")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Void> writeOffBill(@PathVariable UUID billId,
            @RequestBody com.apartmentledger.accounting.dto.BillWriteOffRequest request,
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        billWriteOffService.writeOff(principal.societyId(), billId, request.amountPaise(), request.reason(), principal.userId());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/bills/{billId}/write-off/reverse")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Void> reverseBillWriteOff(@PathVariable UUID billId,
            @RequestBody com.apartmentledger.accounting.dto.BillWriteOffRequest request,
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        billWriteOffService.reverse(principal.societyId(), billId, request.reason(), principal.userId());
        return ResponseEntity.ok().build();
    }

    /** Who wrote off what and why. Read: any admin-tier role, AUDITOR included (class-level rule). */
    @GetMapping("/write-offs")
    public ResponseEntity<List<com.apartmentledger.accounting.dto.BillWriteOffDto>> listBillWriteOffs(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(billWriteOffService.list(principal.societyId()));
    }

    // DS4 (ADM-10): the waiver log, newest first. Read: any admin-tier role, AUDITOR included (class-level rule).
    @GetMapping("/late-fee-waivers")
    public ResponseEntity<List<com.apartmentledger.accounting.entity.LateFeeWaiver>> lateFeeWaivers(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(lateFeeWaiverRepository.findBySocietyIdOrderByCreatedAtDesc(principal.societyId()));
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
    
    /** L1: what recording this payment would do to the bill's late fees, so the form can say it first. */
    @GetMapping("/payments/offline/preview")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<ConfirmPreviewDto> previewOfflinePayment(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @RequestParam UUID billId, @RequestParam long amountPaise,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
            java.time.LocalDate paymentDate) {
        return ResponseEntity.ok(paymentService.previewOffline(principal.societyId(), billId, amountPaise, paymentDate));
    }

    /** L1: what confirming this payment would do. {@code id} as for confirm. */
    @GetMapping("/payments/{id}/confirm-preview")
    public ResponseEntity<ConfirmPreviewDto> previewConfirm(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                            @PathVariable UUID id) {
        return ResponseEntity.ok(submittedPaymentService.submissionId(principal.societyId(), id)
                .map(submission -> submittedPaymentService.preview(principal.societyId(), submission))
                .orElseGet(() -> paymentService.previewFlagged(principal.societyId(), id)));
    }

    // FLAGGED PAYMENT REVIEW (offline payments held back as possible duplicates)
    @GetMapping("/payments/flagged")
    public ResponseEntity<List<AdminPaymentDto>> listFlaggedPayments(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(withActors(paymentService.listFlagged(principal.societyId())));
    }

    /** V3: each payment with who entered it and who confirmed or rejected it. */
    private List<AdminPaymentDto> withActors(List<Payment> payments) {
        PaymentAuditTrail.Trail trail = paymentAuditTrail.of(payments);
        return payments.stream().map(p -> AdminPaymentDto.of(p, trail)).toList();
    }

    // B2: PAYMENTS SUBMITTED BY RESIDENTS WITH A UTR. Auditors may look; the actions below are not for them.
    @GetMapping("/payments/submitted")
    public ResponseEntity<List<com.apartmentledger.accounting.dto.SubmittedPaymentDto>> listSubmittedPayments(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(submittedPaymentService.list(principal.societyId()));
    }

    /**
     * Confirms a resident's submission (all its bills or none) or a FLAGGED payment; each service method
     * re-checks under a lock. {@code id} is the submission's, or a payment's. When late fees would be removed,
     * or (L2) part of the money would become credit, the body must say how much, as confirm-preview showed it;
     * otherwise 409.
     */
    @PostMapping("/payments/{id}/confirm")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<PaymentReviewResponse> confirmPayment(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                                @PathVariable UUID id,
                                                                @RequestBody(required = false) ConfirmPaymentRequest body) {
        Long expected = body == null ? null : body.expectedLateFeeRemovedPaise();
        java.util.Optional<UUID> submission = submittedPaymentService.submissionId(principal.societyId(), id);
        if (submission.isPresent()) {
            submittedPaymentService.confirm(principal.societyId(), submission.get(), principal.userId(), expected,
                    body == null ? null : body.expectedCreditPaise(),
                    body == null ? null : body.expectedLateFeeAddedPaise());
        } else {
            paymentService.confirmFlagged(principal.societyId(), id, principal.userId(), expected);
        }
        return ResponseEntity.ok(new PaymentReviewResponse(id, "CONFIRMED"));
    }

    @PostMapping("/payments/{id}/reject")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<PaymentReviewResponse> rejectPayment(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                               @PathVariable UUID id,
                                                               @RequestBody(required = false) java.util.Map<String, String> body) {
        String note = body == null ? null : body.get("note");
        java.util.Optional<UUID> submission = submittedPaymentService.submissionId(principal.societyId(), id);
        if (submission.isPresent()) {
            submittedPaymentService.reject(principal.societyId(), submission.get(), note, principal.userId());
        } else {
            paymentService.rejectFlagged(principal.societyId(), id, note, principal.userId());
        }
        return ResponseEntity.ok(new PaymentReviewResponse(id, "FAILED"));
    }

    /** Every payment at once, for app versions from before /payments/page. */
    @GetMapping("/payments")
    public ResponseEntity<List<AdminPaymentDto>> getPayments(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                     @RequestParam(required = false) UUID societyId) {
        SecurityUtils.validateSocietyAccess(principal, societyId);
        Paging.requireUnpagedSize(paymentRepository.countBySocietyId(principal.societyId()));
        return ResponseEntity.ok(withActors(paymentRepository.findBySocietyIdOrderByPaymentDateDesc(principal.societyId())));
    }

    @GetMapping(value = "/payments/{id}/receipt", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> getPaymentReceipt(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                    @PathVariable UUID id) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
        if (!payment.getSocietyId().equals(principal.societyId())) {
            throw new ForbiddenException("Payment does not belong to your society");
        }
        PdfReceiptService.requireConfirmed(payment);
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
    public ResponseEntity<org.springframework.core.io.Resource> exportLedger(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) throws java.io.IOException {
        java.nio.file.Path file = ledgerExportService.export(principal.societyId());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentDispositionFormData("attachment", "ledger_report.xlsx");
        headers.setContentLength(java.nio.file.Files.size(file));
        // The file goes away when the download ends, also when the person closes the page halfway.
        return ResponseEntity.ok().headers(headers).body(new org.springframework.core.io.InputStreamResource(
                java.nio.file.Files.newInputStream(file, java.nio.file.StandardOpenOption.DELETE_ON_CLOSE)));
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
    public ResponseEntity<RecurringExpenseTemplate> createRecurringExpense(@AuthenticationPrincipal ApartmentLedgerPrincipal principal, @jakarta.validation.Valid @RequestBody RecurringExpenseTemplateRequest request) {
        SecurityUtils.validateSocietyAccess(principal, request.getSocietyId());
        return ResponseEntity.ok(recurringExpenseService.create(principal.societyId(), request, principal.userId()));
    }

    /** Stops it: no more expenses are posted. The ones already posted stay. */
    @DeleteMapping("/expenses/recurring/{templateId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
    public ResponseEntity<Void> stopRecurringExpense(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                     @PathVariable UUID templateId) {
        recurringExpenseService.stop(principal.societyId(), templateId);
        return ResponseEntity.ok().build();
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
        int failed = recurringExpenseService.generateRecurringExpensesForSociety(principal.societyId());
        return ResponseEntity.ok(failed == 0 ? "Recurring expenses processed successfully"
                : "Recurring expenses processed, but " + failed + " could not be posted");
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
    // RP-007: collections and defaulters take an optional block and/or flatId (of the caller's society).
    // CS-005: each report is also available as PDF, and as XLSX.

    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private static ResponseEntity<byte[]> file(byte[] content, MediaType type, String filename) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(type);
        headers.setContentDispositionFormData("attachment", filename);
        return ResponseEntity.ok().headers(headers).body(content);
    }

    private String societyName(UUID societyId) {
        return societyRepository.findById(societyId).map(com.apartmentledger.auth.entity.Society::getName).orElse("");
    }

    @GetMapping("/reports/defaulters")
    public ResponseEntity<List<DefaulterReportResponse>> getDefaultersReport(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                                             @RequestParam(required = false) UUID societyId,
                                                                             @RequestParam(required = false) String block,
                                                                             @RequestParam(required = false) UUID flatId) {
        SecurityUtils.validateSocietyAccess(principal, societyId);
        return ResponseEntity.ok(reportService.getDefaultersReport(principal.societyId(), block, flatId));
    }

    @GetMapping(value = "/reports/defaulters/export", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    public ResponseEntity<byte[]> exportDefaultersReport(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                         @RequestParam(required = false) String block,
                                                         @RequestParam(required = false) UUID flatId) throws java.io.IOException {
        List<DefaulterReportResponse> rows = reportService.getDefaultersReport(principal.societyId(), block, flatId);
        return file(excelExportService.generateDefaultersListExcel(rows), XLSX, "defaulters_report.xlsx");
    }

    @GetMapping(value = "/reports/defaulters/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> defaultersPdf(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                @RequestParam(required = false) String block,
                                                @RequestParam(required = false) UUID flatId) {
        List<DefaulterReportResponse> rows = reportService.getDefaultersReport(principal.societyId(), block, flatId);
        return file(reportPdfService.defaulters(societyName(principal.societyId()),
                reportService.scopeLabel(principal.societyId(), block, flatId), rows),
                MediaType.APPLICATION_PDF, "defaulters_report.pdf");
    }

    @GetMapping("/reports/collections")
    public ResponseEntity<List<CollectionReportResponse>> getCollectionReport(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                                               @RequestParam(required = false) UUID societyId,
                                                                               @RequestParam(required = false) String block,
                                                                               @RequestParam(required = false) UUID flatId) {
        SecurityUtils.validateSocietyAccess(principal, societyId);
        return ResponseEntity.ok(reportService.getCollectionReport(principal.societyId(), block, flatId));
    }

    @GetMapping(value = "/reports/collections/export", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    public ResponseEntity<byte[]> exportCollectionReport(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                         @RequestParam(required = false) String block,
                                                         @RequestParam(required = false) UUID flatId) throws java.io.IOException {
        List<CollectionReportResponse> rows = reportService.getCollectionReport(principal.societyId(), block, flatId);
        return file(excelExportService.generateCollectionReportExcel(rows), XLSX, "collection_report.xlsx");
    }

    @GetMapping(value = "/reports/collections/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> collectionsPdf(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                 @RequestParam(required = false) String block,
                                                 @RequestParam(required = false) UUID flatId) {
        List<CollectionReportResponse> rows = reportService.getCollectionReport(principal.societyId(), block, flatId);
        return file(reportPdfService.collections(societyName(principal.societyId()),
                reportService.scopeLabel(principal.societyId(), block, flatId), rows),
                MediaType.APPLICATION_PDF, "collection_report.pdf");
    }

    /** RP-003: expenses dated from..to (inclusive), itemised and totalled per category. */
    @GetMapping("/reports/expenses")
    public ResponseEntity<ExpenseReportResponse> getExpenseReport(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate to,
            @RequestParam(required = false) UUID categoryId) {
        return ResponseEntity.ok(reportService.getExpenseReport(principal.societyId(), from, to, categoryId));
    }

    @GetMapping(value = "/reports/expenses/export", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    public ResponseEntity<byte[]> exportExpenseReport(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate to,
            @RequestParam(required = false) UUID categoryId) throws java.io.IOException {
        ExpenseReportResponse report = reportService.getExpenseReport(principal.societyId(), from, to, categoryId);
        return file(excelExportService.generateExpenseReportExcel(report), XLSX, "expense_report.xlsx");
    }

    @GetMapping(value = "/reports/expenses/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> expenseReportPdf(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate to,
            @RequestParam(required = false) UUID categoryId) {
        ExpenseReportResponse report = reportService.getExpenseReport(principal.societyId(), from, to, categoryId);
        String scope = categoryId == null ? null : "Category: " + report.categories().stream()
                .findFirst().map(ExpenseReportResponse.CategoryTotal::categoryName).orElse("no expenses");
        return file(reportPdfService.expenses(societyName(principal.societyId()), scope, report),
                MediaType.APPLICATION_PDF, "expense_report.pdf");
    }

    @GetMapping("/reports/pnl")
    public ResponseEntity<ProfitAndLossResponse> getProfitAndLoss(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        return ResponseEntity.ok(ledgerService.getProfitAndLoss(principal.societyId(), from, to));
    }

    @GetMapping(value = "/reports/pnl/export", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    public ResponseEntity<byte[]> exportProfitAndLoss(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate to) throws java.io.IOException {
        return file(excelExportService.generateProfitAndLossExcel(ledgerService.getProfitAndLoss(principal.societyId(), from, to)),
                XLSX, "income_and_expenditure.xlsx");
    }

    @GetMapping(value = "/reports/pnl/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> profitAndLossPdf(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        return file(reportPdfService.profitAndLoss(societyName(principal.societyId()),
                ledgerService.getProfitAndLoss(principal.societyId(), from, to)),
                MediaType.APPLICATION_PDF, "income_and_expenditure.pdf");
    }

    @GetMapping("/reports/balance-sheet")
    public ResponseEntity<BalanceSheetResponse> getBalanceSheet(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(ledgerService.getBalanceSheet(principal.societyId()));
    }

    @GetMapping(value = "/reports/balance-sheet/export", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    public ResponseEntity<byte[]> exportBalanceSheet(@AuthenticationPrincipal ApartmentLedgerPrincipal principal)
            throws java.io.IOException {
        return file(excelExportService.generateBalanceSheetExcel(ledgerService.getBalanceSheet(principal.societyId())),
                XLSX, "balance_sheet.xlsx");
    }

    @GetMapping(value = "/reports/balance-sheet/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> balanceSheetPdf(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return file(reportPdfService.balanceSheet(societyName(principal.societyId()),
                ledgerService.getBalanceSheet(principal.societyId())),
                MediaType.APPLICATION_PDF, "balance_sheet.pdf");
    }

    // SCHEDULER
    @PostMapping("/scheduler/late-fees")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<String> triggerLateFees(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        // Only the caller's society; the request already carries its tenant context.
        int failed = accountingScheduler.processLateFeesForSociety(principal.societyId());
        return ResponseEntity.ok(failed == 0 ? "Late fees processed successfully"
                : "Late fees processed, but " + failed + " bills failed");
    }
}
