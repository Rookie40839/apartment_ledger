package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.Expense;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ExpenseRepository extends JpaRepository<Expense, UUID> {
    List<Expense> findBySocietyIdAndDeletedFalseOrderByExpenseDateDesc(UUID societyId);
    List<Expense> findByCategoryIdAndDeletedFalseOrderByExpenseDateDesc(UUID categoryId);
}
