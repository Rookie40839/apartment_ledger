package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.Expense;
import org.springframework.data.jpa.repository.JpaRepository;

import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ExpenseRepository extends JpaRepository<Expense, UUID> {
    /** Load an expense to delete it: two deletes at once must not both reverse it. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Expense e where e.id = :id")
    Optional<Expense> findByIdForUpdate(@Param("id") UUID id);

    List<Expense> findBySocietyIdAndDeletedFalseOrderByExpenseDateDesc(UUID societyId);
    List<Expense> findByCategoryIdAndDeletedFalseOrderByExpenseDateDesc(UUID categoryId);

    @Query("SELECT COALESCE(SUM(e.amountPaise), 0) FROM Expense e " +
           "WHERE e.categoryId = :categoryId AND e.expenseDate BETWEEN :startDate AND :endDate AND e.deleted = false")
    Long sumAmountByCategoryIdAndExpenseDateBetweenAndDeletedFalse(
            @Param("categoryId") UUID categoryId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);
}
