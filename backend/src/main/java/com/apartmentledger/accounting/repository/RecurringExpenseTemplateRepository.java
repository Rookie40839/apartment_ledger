package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.RecurringExpenseTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public interface RecurringExpenseTemplateRepository extends JpaRepository<RecurringExpenseTemplate, UUID> {
    List<RecurringExpenseTemplate> findBySocietyIdAndActiveTrue(UUID societyId);
    List<RecurringExpenseTemplate> findByActiveTrueAndNextRunAtBefore(ZonedDateTime time);
    List<RecurringExpenseTemplate> findBySocietyIdAndActiveTrueAndNextRunAtBefore(UUID societyId, ZonedDateTime time);
}
