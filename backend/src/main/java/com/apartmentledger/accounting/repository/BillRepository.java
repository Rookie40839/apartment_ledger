package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.Bill;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BillRepository extends JpaRepository<Bill, UUID>, JpaSpecificationExecutor<Bill> {
    List<Bill> findBySocietyIdOrderByBillingMonthDesc(UUID societyId);
    List<Bill> findByFlatIdOrderByBillingMonthDesc(UUID flatId);
    List<Bill> findBySocietyId(UUID societyId);
    List<Bill> findByFlatId(UUID flatId);
    /** With status VOID: the bill that stands, if there is one. A voided month can be billed again. */
    Optional<Bill> findByFlatIdAndBillingMonthAndBillTypeAndStatusNot(UUID flatId, LocalDate billingMonth, String billType, String status);
    List<Bill> findBySocietyIdAndStatus(UUID societyId, String status);
    List<Bill> findBySocietyIdAndStatusIn(UUID societyId, List<String> statuses);
    List<Bill> findBySocietyIdAndDueDateAndStatusIn(UUID societyId, LocalDate dueDate, List<String> statuses);
    long countBySocietyIdAndDueDateBetweenAndStatusIn(UUID societyId, LocalDate from, LocalDate to, List<String> statuses);

    /**
     * Load a bill to change it. Every code path that changes a bill starts here and checks the bill
     * again after the lock: what it read before may be out of date.
     *
     * <p>Lock order, everywhere, so that no two transactions wait for each other: submission, then
     * payment, then bills (ascending id when several), then flat.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Bill b where b.id = :id")
    Optional<Bill> findByIdForUpdate(@Param("id") UUID id);

    /** Ids only: a bill read without a lock must not be changed. Oldest due date first. */
    @Query("select b.id from Bill b where b.flatId = :flatId and b.status in ('PENDING', 'PARTIALLY_PAID', 'OVERDUE') "
            + "order by b.dueDate, b.billingMonth, b.id")
    List<UUID> findOpenBillIds(@Param("flatId") UUID flatId);

    interface BillTotals {
        long getBillCount();

        long getBilledPaise();

        long getCollectedPaise();

        long getDuePaise();

        long getOverduePaise();
    }

    /** Bills with a month in [from, to), without void ones. Due and overdue as in AccountingListService.matches. */
    @Query("""
            select count(b) as billCount,
                   coalesce(sum(b.totalPaise), 0L) as billedPaise,
                   coalesce(sum(b.amountPaidPaise), 0L) as collectedPaise,
                   coalesce(sum(case when b.status <> 'PAID' and b.totalPaise - b.amountPaidPaise - b.writtenOffPaise > 0
                                then b.totalPaise - b.amountPaidPaise - b.writtenOffPaise else 0L end), 0L) as duePaise,
                   coalesce(sum(case when b.status <> 'PAID' and b.totalPaise - b.amountPaidPaise - b.writtenOffPaise > 0
                                      and (b.status = 'OVERDUE' or b.dueDate < :today)
                                then b.totalPaise - b.amountPaidPaise - b.writtenOffPaise else 0L end), 0L) as overduePaise
              from Bill b
             where b.societyId = :societyId and b.status not in ('VOID', 'CANCELLED')
               and b.billingMonth >= :from and b.billingMonth < :to""")
    BillTotals summarize(@Param("societyId") UUID societyId, @Param("from") LocalDate from, @Param("to") LocalDate to,
                         @Param("today") LocalDate today);

    @Query("select distinct b.billingMonth from Bill b where b.societyId = :societyId order by b.billingMonth desc")
    List<LocalDate> findBillingMonths(@Param("societyId") UUID societyId);

    @Query("select new com.apartmentledger.accounting.dto.BilledFlatDto(b.flatId, b.aptCode) from Bill b "
            + "where b.societyId = :societyId group by b.flatId, b.aptCode order by max(b.billingMonth) desc, b.aptCode")
    List<com.apartmentledger.accounting.dto.BilledFlatDto> findBilledFlats(@Param("societyId") UUID societyId);

    long countBySocietyId(UUID societyId);

    /** What the society's bills past their due date still owe. */
    @Query("select coalesce(sum(b.totalPaise - b.amountPaidPaise - b.writtenOffPaise), 0L) from Bill b "
            + "where b.societyId = :societyId and b.status not in ('PAID', 'VOID') and b.dueDate < :today")
    long sumOverdue(@Param("societyId") UUID societyId, @Param("today") LocalDate today);

    @Query("select b.flatId from Bill b where b.id = :id")
    Optional<UUID> findFlatId(@Param("id") UUID id);
}
