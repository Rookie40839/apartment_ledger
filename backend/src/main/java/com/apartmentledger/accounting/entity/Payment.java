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
    private String status = "PENDING"; // PENDING, CONFIRMED, FAILED, FLAGGED

    @Column(name = "receipt_s3_key", length = 500)
    private String receiptS3Key;

    @Column(name = "receipt_sent_at")
    private ZonedDateTime receiptSentAt;

    @Column(name = "recorded_by")
    private UUID recordedBy;

    @Column(name = "notes")
    private String notes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private ZonedDateTime createdAt = ZonedDateTime.now();
}
