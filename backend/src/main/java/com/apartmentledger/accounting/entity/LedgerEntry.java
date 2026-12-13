package com.apartmentledger.accounting.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.ZonedDateTime;
import java.util.UUID;

@Getter
@Setter
@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "flat_id")
    private UUID flatId;

    @Column(name = "apt_code", length = 12)
    private String aptCode;

    @Column(name = "account_type", nullable = false, length = 50)
    private String accountType; // MAINTENANCE_INCOME, EXPENSE, BANK, LATE_FEE, SPECIAL_CHARGE, MANUAL

    @Column(name = "entry_type", nullable = false, length = 10)
    private String entryType; // DEBIT, CREDIT

    @Column(name = "amount_paise", nullable = false)
    private Long amountPaise;

    @Column(name = "description", nullable = false, length = 500)
    private String description;

    @Column(name = "reference_type", length = 30)
    private String referenceType; // BILL, PAYMENT, EXPENSE, JOURNAL, REVERSAL

    @Column(name = "reference_id")
    private UUID referenceId;

    /** Set on the advance pair held from an online payment: the idempotency key for Razorpay captures. */
    @Column(name = "razorpay_payment_id", length = 200)
    private String razorpayPaymentId;

    @Column(name = "reversal_of_id")
    private UUID reversalOfId;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private ZonedDateTime createdAt = ZonedDateTime.now();
}
