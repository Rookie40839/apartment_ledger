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

    /** Load a template to post it: the nightly job and the manual trigger must not both post one run. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select t from RecurringExpenseTemplate t where t.id = :id")
    java.util.Optional<RecurringExpenseTemplate> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") UUID id);
}
