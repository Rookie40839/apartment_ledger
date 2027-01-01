package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID>,
        org.springframework.data.jpa.repository.JpaSpecificationExecutor<Payment> {
    long countBySocietyId(UUID societyId);
    List<Payment> findBySocietyIdOrderByPaymentDateDesc(UUID societyId);
    List<Payment> findByFlatIdOrderByPaymentDateDesc(UUID flatId);
    List<Payment> findByBillIdOrderByPaymentDateDesc(UUID billId);
    Optional<Payment> findByRazorpayPaymentId(String razorpayPaymentId);
    boolean existsByFlatIdAndStatusAndCreatedAtAfter(UUID flatId, String status, java.time.ZonedDateTime after);
    boolean existsByBillIdAndAmountPaiseAndStatusInAndCreatedAtAfter(UUID billId, Long amountPaise,
            java.util.Collection<String> statuses, java.time.ZonedDateTime after);
    List<Payment> findBySocietyIdAndStatusOrderByCreatedAtDesc(UUID societyId, String status);
    List<Payment> findBySubmissionIdIn(java.util.Collection<UUID> submissionIds);
    boolean existsByFlatIdAndStatus(UUID flatId, String status);
    long countByBillIdAndStatus(UUID billId, String status);

    /** V4: bills with at least one payment a resident submitted and the committee has not decided on. */
    @org.springframework.data.jpa.repository.Query(
            "select distinct p.billId from Payment p where p.societyId = :societyId and p.status = 'SUBMITTED'")
    java.util.Set<UUID> findWaitingBillIds(@org.springframework.data.repository.query.Param("societyId") UUID societyId);

    /** The same for one bill. Exact while the caller holds the bill lock: a submission takes it too. */
    @org.springframework.data.jpa.repository.Query(
            "select count(p) > 0 from Payment p where p.billId = :billId and p.status = 'SUBMITTED'")
    boolean isWaiting(@org.springframework.data.repository.query.Param("billId") UUID billId);

    /** Confirmed since [from]: by its review time, or when it was recorded if it needed no review. */
    @org.springframework.data.jpa.repository.Query("""
            select p from Payment p where p.societyId = :societyId and p.status = 'CONFIRMED'
              and coalesce(p.reviewedAt, p.createdAt) >= :from""")
    List<Payment> findConfirmedSince(@org.springframework.data.repository.query.Param("societyId") UUID societyId,
                                     @org.springframework.data.repository.query.Param("from") java.time.ZonedDateTime from);

    @org.springframework.data.jpa.repository.Query(
            "select coalesce(sum(p.amountPaise), 0) from Payment p where p.billId = :billId and p.status = :status")
    long sumAmountByBillIdAndStatus(@org.springframework.data.repository.query.Param("billId") UUID billId,
                                    @org.springframework.data.repository.query.Param("status") String status);

    /** Claimed by another submission, or typed by the committee as the reference of a recorded payment. */
    @org.springframework.data.jpa.repository.Query(nativeQuery = true, value = """
            select exists (select 1 from payments p where p.society_id = :societyId
              and p.status in ('SUBMITTED', 'CONFIRMED', 'FLAGGED')
              and (p.utr_normalized = :utr or upper(regexp_replace(p.reference_id, '\\s', '', 'g')) = :utr))""")
    boolean utrAlreadyUsed(@org.springframework.data.repository.query.Param("societyId") UUID societyId,
                           @org.springframework.data.repository.query.Param("utr") String utr);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from Payment p where p.id = :id")
    Optional<Payment> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") UUID id);
}
