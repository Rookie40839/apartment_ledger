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
@Table(name = "payments")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "bill_id", nullable = false)
    private UUID billId;

    @Column(name = "flat_id", nullable = false)
    private UUID flatId;

    @Column(name = "apt_code", nullable = false, length = 12)
    private String aptCode;

    @Column(name = "amount_paise", nullable = false)
    private Long amountPaise;

    @Column(name = "payment_method", nullable = false, length = 20)
    private String paymentMethod; // ONLINE, CASH, CHEQUE, UPI, NEFT, BANK_TRANSFER, ADVANCE

    @Column(name = "payment_date", nullable = false)
    private LocalDate paymentDate;

    @Column(name = "reference_id", length = 200)
    private String referenceId;

    @Column(name = "razorpay_order_id", length = 200)
    private String razorpayOrderId;

    @Column(name = "razorpay_payment_id", length = 200)
    private String razorpayPaymentId;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "PENDING"; // PENDING, SUBMITTED, CONFIRMED, FAILED, FLAGGED

    @Column(name = "receipt_s3_key", length = 500)
    private String receiptS3Key;

    @Column(name = "receipt_sent_at")
    private ZonedDateTime receiptSentAt;

    @Column(name = "recorded_by")
    private UUID recordedBy;

    @Column(name = "notes")
    private String notes;

    /** V2: the resident's transfer this payment is a part of. Null for anything a resident did not submit. */
    @Column(name = "submission_id")
    private UUID submissionId;

    /** B2: set when a resident submitted this payment with its UTR. */
    @Column(name = "submitted_by")
    private UUID submittedBy;

    @Column(name = "submitted_at")
    private ZonedDateTime submittedAt;

    /** Who confirmed or rejected a held payment, and the note a rejection gives the resident. */
    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private ZonedDateTime reviewedAt;

    @Column(name = "review_note", length = 500)
    private String reviewNote;

    /** referenceId without spaces, uppercased. Only on submitted payments; the parts of one submission share it. */
    @Column(name = "utr_normalized", length = 40)
    private String utrNormalized;

    @Column(name = "created_at", nullable = false, updatable = false)
    private ZonedDateTime createdAt = ZonedDateTime.now();
}
