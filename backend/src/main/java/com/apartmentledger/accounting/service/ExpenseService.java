package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.ExpenseRequest;
import com.apartmentledger.accounting.entity.Expense;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.repository.ExpenseRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import com.apartmentledger.accounting.repository.ExpenseCategoryRepository;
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

    @Transactional
    public Expense recordExpense(ExpenseRequest request, UUID adminId) {
        Expense expense = new Expense();
        expense.setSocietyId(request.getSocietyId());
        expense.setCategoryId(request.getCategoryId());
        expense.setExpenseDate(request.getExpenseDate());
        expense.setAmountPaise(request.getAmountPaise());
        expense.setVendor(request.getVendor());
        expense.setDescription(request.getDescription());
        expense.setCreatedBy(adminId);

        if (request.getInvoiceFileName() != null && !request.getInvoiceFileName().isEmpty()) {
            // Mock S3 upload
            expense.setInvoiceS3Key("s3://mock-bucket/" + request.getSocietyId() + "/expenses/" + request.getInvoiceFileName());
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
    @Transactional
    public void softDeleteExpense(UUID societyId, UUID expenseId, UUID adminId, String reason) {
        Expense expense = expenseRepository.findById(expenseId)
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));

        if (!expense.getSocietyId().equals(societyId)) {
            throw new BadRequestException("Expense does not belong to this society");
        }

        if (expense.getDeleted()) {
            throw new IllegalStateException("Expense is already deleted");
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

    public List<Expense> getExpenses(UUID societyId) {
        return expenseRepository.findBySocietyIdAndDeletedFalseOrderByExpenseDateDesc(societyId);
    }
}
