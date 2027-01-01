package com.apartmentledger.accounting.service;

import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.accounting.dto.ExpenseRequest;
import com.apartmentledger.accounting.entity.Expense;
import com.apartmentledger.accounting.entity.ExpenseCategory;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.repository.ExpenseRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ConflictException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.apartmentledger.accounting.repository.ExpenseCategoryRepository;
import com.apartmentledger.operations.service.S3StorageService;
import java.util.Map;
import java.util.Set;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExpenseService {

    private final ExpenseRepository expenseRepository;
    private final ExpenseCategoryRepository expenseCategoryRepository;
    private final LedgerService ledgerService;
    private final S3StorageService s3StorageService;

    public static final long MAX_INVOICE_BYTES = 5L * 1024 * 1024;
    public static final Set<String> INVOICE_CONTENT_TYPES =
            Set.of("application/pdf", "image/png", "image/jpeg", "image/webp");

    public Map<String, String> getInvoiceUploadUrl(UUID societyId, String fileName, String contentType, long sizeBytes) {
        if (contentType == null || !INVOICE_CONTENT_TYPES.contains(contentType.toLowerCase())) {
            throw new BadRequestException("Invoice must be a PDF, PNG, JPEG or WebP file");
        }
        if (sizeBytes <= 0 || sizeBytes > MAX_INVOICE_BYTES) {
            throw new BadRequestException("Invoice size must be between 1 byte and 5 MB");
        }
        String base = (fileName == null) ? "" : fileName.replace("\\", "/");
        int slash = base.lastIndexOf('/');
        if (slash >= 0) base = base.substring(slash + 1);
        String sanitized = base.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (sanitized.isBlank() || sanitized.equals(".") || sanitized.equals("..")) sanitized = "invoice";
        String key = invoiceKeyPrefix(societyId) + UUID.randomUUID() + "/" + sanitized;
        return Map.of("url", s3StorageService.generateUploadPresignedUrl(key, contentType.toLowerCase()), "s3Key", key);
    }

    public String getInvoiceDownloadUrl(UUID societyId, UUID expenseId) {
        Expense expense = expenseRepository.findById(expenseId)
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
        if (!expense.getSocietyId().equals(societyId)) {
            throw new ResourceNotFoundException("Expense not found");
        }
        if (expense.getInvoiceS3Key() == null || expense.getInvoiceS3Key().isBlank()) {
            throw new ResourceNotFoundException("This expense has no invoice");
        }
        return s3StorageService.generateDownloadPresignedUrl(expense.getInvoiceS3Key());
    }

    static String invoiceKeyPrefix(UUID societyId) {
        return "societies/" + societyId + "/expenses/";
    }

    private void validateInvoiceKey(UUID societyId, String key) {
        if (!key.startsWith(invoiceKeyPrefix(societyId)) || key.contains("..") || key.length() > 500) {
            throw new BadRequestException("Invalid invoice reference");
        }
    }

    private void validate(ExpenseRequest request) {
        if (request.getAmountPaise() == null || request.getAmountPaise() <= 0) {
            throw new BadRequestException("The amount must be more than zero");
        }
        if (request.getExpenseDate() == null) {
            throw new BadRequestException("The expense date is required");
        }
        if (request.getExpenseDate().isAfter(com.apartmentledger.common.AppTime.today())) {
            throw new BadRequestException("The expense date cannot be in the future");
        }
        if (request.getDescription() == null || request.getDescription().isBlank()) {
            throw new BadRequestException("Say what the expense was for");
        }
        if (request.getVendor() != null && request.getVendor().length() > 200) {
            throw new BadRequestException("The vendor name can be at most 200 characters");
        }
        if (request.getCategoryId() == null || expenseCategoryRepository.findById(request.getCategoryId())
                .filter(c -> request.getSocietyId().equals(c.getSocietyId())).isEmpty()) {
            throw new BadRequestException("Choose one of your society's expense categories");
        }
    }

    @Auditable(module = "ACCOUNTING", action = "RECORD_EXPENSE")
    @Transactional
    public Expense recordExpense(ExpenseRequest request, UUID adminId) {
        validate(request);
        Expense expense = new Expense();
        expense.setSocietyId(request.getSocietyId());
        expense.setCategoryId(request.getCategoryId());
        expense.setExpenseDate(request.getExpenseDate());
        expense.setAmountPaise(request.getAmountPaise());
        expense.setVendor(request.getVendor());
        expense.setDescription(request.getDescription());
        expense.setCreatedBy(adminId);

        if (request.getInvoiceS3Key() != null && !request.getInvoiceS3Key().isBlank()) {
            validateInvoiceKey(request.getSocietyId(), request.getInvoiceS3Key());
            expense.setInvoiceS3Key(request.getInvoiceS3Key());
        }

        expense = expenseRepository.save(expense);

        // Paired double-entry: DEBIT the expense account, CREDIT bank (cash paid out).
        // Previously only the DEBIT side was recorded here, same class of bug as the
        // unpaired bill/payment entries — see BillingService.generateBills().
        LedgerEntry entry = ledgerService.recordEntry(
                request.getSocietyId(),
                null,
                null,
                "EXPENSE",
                "DEBIT",
                request.getAmountPaise(),
                request.getDescription(),
                "EXPENSE",
                expense.getId(),
                adminId
        );
        ledgerService.recordEntry(
                request.getSocietyId(),
                null,
                null,
                "BANK",
                "CREDIT",
                request.getAmountPaise(),
                request.getDescription(),
                "EXPENSE",
                expense.getId(),
                adminId
        );

        // Budget check per BS-05 line 1269:
        // Compare total monthly expenses for category to expense_categories.monthly_budget_paise.
        // If exceeded, set warningBudgetExceeded = true (does not block save).
        LocalDate expDate = request.getExpenseDate();
        LocalDate firstDayOfMonth = expDate.withDayOfMonth(1);
        LocalDate lastDayOfMonth = expDate.withDayOfMonth(expDate.lengthOfMonth());

        Long currentMonthTotal = expenseRepository.sumAmountByCategoryIdAndExpenseDateBetweenAndDeletedFalse(
                request.getCategoryId(), firstDayOfMonth, lastDayOfMonth);

        var categoryOpt = expenseCategoryRepository.findById(request.getCategoryId());
        if (categoryOpt.isPresent() && categoryOpt.get().getMonthlyBudgetPaise() != null && currentMonthTotal > categoryOpt.get().getMonthlyBudgetPaise()) {
            expense.setWarningBudgetExceeded(true);
        }

        return expense;
    }

    // societyId now comes from the caller's JWT (via the controller), never from the
    // client-supplied expenseId alone. Previously this method had no ownership check
    // at all — any admin could soft-delete (and inject a reversal ledger entry into)
    // another society's expense just by guessing/enumerating expenseId.
    @Auditable(module = "ACCOUNTING", action = "DELETE_EXPENSE")
    @Transactional
    public void softDeleteExpense(UUID societyId, UUID expenseId, UUID adminId, String reason) {
        Expense expense = expenseRepository.findByIdForUpdate(expenseId)
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));

        if (!expense.getSocietyId().equals(societyId)) {
            throw new BadRequestException("Expense does not belong to this society");
        }

        if (expense.getDeleted()) {
            throw new ConflictException("Expense is already deleted");
        }

        expense.setDeleted(true);

        // Generate paired reversal ledger entries (both sides of the original expense)
        LedgerEntry reversal = ledgerService.recordEntry(
                expense.getSocietyId(),
                null,
                null,
                "EXPENSE",
                "CREDIT",
                expense.getAmountPaise(),
                "Reversal of expense: " + reason,
                "REVERSAL",
                expense.getId(),
                adminId
        );
        ledgerService.recordEntry(
                expense.getSocietyId(),
                null,
                null,
                "BANK",
                "DEBIT",
                expense.getAmountPaise(),
                "Reversal of expense: " + reason,
                "REVERSAL",
                expense.getId(),
                adminId
        );

        expense.setReversalLedgerEntryId(reversal.getId());
        expenseRepository.save(expense);
    }

    /**
     * EX-004: each category's spend this IST month against its monthly budget. budgetUsedPercent
     * is null without a budget; overBudget is true once spend is above it.
     */
    public List<ExpenseCategory> withBudgetUsage(List<ExpenseCategory> categories) {
        LocalDate today = com.apartmentledger.common.AppTime.today();
        LocalDate first = today.withDayOfMonth(1);
        LocalDate last = today.withDayOfMonth(today.lengthOfMonth());
        for (ExpenseCategory category : categories) {
            long spent = expenseRepository.sumAmountByCategoryIdAndExpenseDateBetweenAndDeletedFalse(category.getId(), first, last);
            Long budget = category.getMonthlyBudgetPaise();
            category.setSpentThisMonthPaise(spent);
            category.setBudgetUsedPercent(budget == null || budget <= 0 ? null : (int) Math.min(spent * 100 / budget, Integer.MAX_VALUE));
            category.setOverBudget(budget != null && budget > 0 && spent > budget);
        }
        return categories;
    }

    /** Sets (or, with null, clears) a category's monthly budget. */
    @com.apartmentledger.common.audit.Auditable(module = "ACCOUNTING", action = "SET_EXPENSE_BUDGET")
    @Transactional
    public ExpenseCategory setMonthlyBudget(UUID societyId, UUID categoryId, Long monthlyBudgetPaise) {
        if (monthlyBudgetPaise != null && monthlyBudgetPaise <= 0) {
            throw new BadRequestException("The monthly budget must be more than zero, or empty for no budget");
        }
        ExpenseCategory category = expenseCategoryRepository.findById(categoryId)
                .filter(c -> societyId.equals(c.getSocietyId()))
                .orElseThrow(() -> new ResourceNotFoundException("Expense category not found"));
        category.setMonthlyBudgetPaise(monthlyBudgetPaise);
        return withBudgetUsage(List.of(expenseCategoryRepository.save(category))).get(0);
    }

    public List<Expense> getExpenses(UUID societyId) {
        com.apartmentledger.common.paging.Paging.requireUnpagedSize(expenseRepository.countBySocietyIdAndDeletedFalse(societyId));
        return expenseRepository.findBySocietyIdAndDeletedFalseOrderByExpenseDateDesc(societyId);
    }
}
