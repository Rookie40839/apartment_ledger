package com.apartmentledger.accounting.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** V2: one transfer (one UTR) a resident made, split over one or more bills of their flat. */
@Getter
@Setter
@Entity
@Table(name = "payment_submissions")
public class PaymentSubmission {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "flat_id", nullable = false)
    private UUID flatId;

    /** As the resident typed it. */
    @Column(name = "utr", nullable = false, length = 200)
    private String utr;

    /** Without spaces, uppercased. Unique per society unless rejected. */
    @Column(name = "utr_normalized", nullable = false, length = 40)
    private String utrNormalized;

    @Column(name = "payment_method", nullable = false, length = 20)
    private String paymentMethod;

    @Column(name = "payment_date", nullable = false)
    private LocalDate paymentDate;

    @Column(name = "total_paise", nullable = false)
    private Long totalPaise;

    /** L2: sent on top of the bill parts, to keep as credit for the flat. Included in {@link #totalPaise}. */
    @Column(name = "extra_paise", nullable = false)
    private Long extraPaise = 0L;

    @Column(name = "status", nullable = false, length = 20)
    private String status; // SUBMITTED, CONFIRMED, FAILED

    @Column(name = "note")
    private String note;

    @Column(name = "review_note", length = 500)
    private String reviewNote;

    @Column(name = "submitted_by", nullable = false)
    private UUID submittedBy;

    @Column(name = "submitted_at", nullable = false)
    private ZonedDateTime submittedAt;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private ZonedDateTime reviewedAt;
}
