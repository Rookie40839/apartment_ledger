package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.PaymentSubmission;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentSubmissionRepository extends JpaRepository<PaymentSubmission, UUID> {
    List<PaymentSubmission> findBySocietyIdAndStatusOrderBySubmittedAtAsc(UUID societyId, String status);
    long countBySocietyIdAndStatus(UUID societyId, String status);

    /** At most one exists among SUBMITTED and CONFIRMED: payment_submissions_society_utr_key. */
    Optional<PaymentSubmission> findFirstBySocietyIdAndUtrNormalizedAndStatusIn(
            UUID societyId, String utrNormalized, Collection<String> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from PaymentSubmission s where s.id = :id")
    Optional<PaymentSubmission> findByIdForUpdate(@Param("id") UUID id);
}
