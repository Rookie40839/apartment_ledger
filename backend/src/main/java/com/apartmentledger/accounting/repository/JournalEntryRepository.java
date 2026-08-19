package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.JournalEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface JournalEntryRepository extends JpaRepository<JournalEntry, UUID> {
    List<JournalEntry> findBySocietyIdOrderByEntryDateDesc(UUID societyId);
}
