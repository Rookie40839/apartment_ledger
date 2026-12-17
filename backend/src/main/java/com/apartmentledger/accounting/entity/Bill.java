package com.apartmentledger.accounting.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.UUID;

@Getter
@Setter
@Entity
@Table(name = "bills")
public class Bill {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "flat_id", nullable = false)
    private UUID flatId;

    @Column(name = "apt_code", nullable = false, length = 12)
    private String aptCode;

    @Column(name = "billing_month", nullable = false)
    private LocalDate billingMonth;

    @Column(name = "base_amount_paise", nullable = false)
    private Long baseAmountPaise;

    @Column(name = "late_fee_paise", nullable = false)
    private Long lateFeePaise = 0L;

    @Column(name = "total_paise", nullable = false)
    private Long totalPaise;

    @Column(name = "amount_paid_paise", nullable = false)
    private Long amountPaidPaise = 0L;

    /** Dues the committee gave up on (bill_write_offs). See {@link #outstandingPaise()}. */
    @Column(name = "written_off_paise", nullable = false)
    private Long writtenOffPaise = 0L;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "PENDING"; // PENDING, PAID, PARTIALLY_PAID, OVERDUE, VOID

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "void_reason")
    private String voidReason;

    @Column(name = "void_by")
    private UUID voidBy;

    @Column(name = "void_at")
    private ZonedDateTime voidAt;

    @Column(name = "late_fee_waive_reason", length = 300)
    private String lateFeeWaiveReason;

    /** W5: no late fee before this day, for a bill made after its own due date. Null for every other bill. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "late_fee_from")
    private LocalDate lateFeeFrom;

    /** V4: the first night a late fee was due but held back, because a payment for this bill was waiting. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "late_fee_skipped_on")
    private LocalDate lateFeeSkippedOn;

    /** Every writer locks the bill first (BillRepository.findByIdForUpdate); this catches one that forgets. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "bill_type", nullable = false, length = 20)
    private String billType = "MAINTENANCE"; // MAINTENANCE, SPECIAL_CHARGE

    @Column(name = "description", length = 300)
    private String description;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private ZonedDateTime createdAt = ZonedDateTime.now();

    /** What is still owed: total, less paid, less written off. The only place Java makes this sum. */
    public long outstandingPaise() {
        return totalPaise - amountPaidPaise - writtenOffPaise;
    }
}
