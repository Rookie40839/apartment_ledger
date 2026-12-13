package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.LedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {
    List<LedgerEntry> findBySocietyIdOrderByCreatedAtDesc(UUID societyId);
    List<LedgerEntry> findBySocietyIdAndAccountTypeOrderByCreatedAtDesc(UUID societyId, String accountType);
    List<LedgerEntry> findByFlatIdOrderByCreatedAtDesc(UUID flatId);
    List<LedgerEntry> findByReferenceTypeAndReferenceId(String referenceType, UUID referenceId);
    boolean existsByRazorpayPaymentIdAndAccountType(String razorpayPaymentId, String accountType);
    List<LedgerEntry> findBySocietyIdAndFlatIdAndAccountTypeOrderByCreatedAtAsc(UUID societyId, UUID flatId, String accountType);
    List<LedgerEntry> findBySocietyIdAndCreatedAtBetweenOrderByCreatedAtAsc(UUID societyId, ZonedDateTime from, ZonedDateTime to);
}
