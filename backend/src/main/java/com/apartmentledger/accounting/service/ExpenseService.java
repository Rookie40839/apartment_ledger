package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.ExpenseRequest;
import com.apartmentledger.accounting.entity.Expense;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.repository.ExpenseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExpenseService {

    private final ExpenseRepository expenseRepository;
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

        // Auto-generate Ledger Entry for Expense (Debit)
        LedgerEntry entry = ledgerService.recordEntry(
                request.getSocietyId(),
                null,
                "SOCIETY",
                "SOCIETY_EXPENSE",
                "DEBIT",
                request.getAmountPaise(),
                request.getDescription(),
                "EXPENSE",
                expense.getId(),
                adminId
        );

        return expense;
    }

    @Transactional
    public void softDeleteExpense(UUID expenseId, UUID adminId, String reason) {
        Expense expense = expenseRepository.findById(expenseId)
                .orElseThrow(() -> new IllegalArgumentException("Expense not found"));

        if (expense.getDeleted()) {
            throw new IllegalStateException("Expense is already deleted");
        }

        expense.setDeleted(true);

        // Generate Reversal Ledger Entry (Credit)
        LedgerEntry reversal = ledgerService.recordEntry(
                expense.getSocietyId(),
                null,
                "SOCIETY",
                "SOCIETY_EXPENSE_REVERSAL",
                "CREDIT",
                expense.getAmountPaise(),
                "Reversal of expense: " + reason,
                "EXPENSE",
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
