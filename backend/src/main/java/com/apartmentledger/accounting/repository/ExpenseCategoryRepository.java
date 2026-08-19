package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.ExpenseCategory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ExpenseCategoryRepository extends JpaRepository<ExpenseCategory, UUID> {
    List<ExpenseCategory> findBySocietyId(UUID societyId);
    Optional<ExpenseCategory> findBySocietyIdAndName(UUID societyId, String name);
}
