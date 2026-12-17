package com.apartmentledger.accounting.entity;

import jakarta.persistence.*;
import java.time.ZonedDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** One write-off of a bill, full or partial. Kept when reversed. */
@Getter
@Setter
@Entity
@Table(name = "bill_write_offs")
public class BillWriteOff {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "bill_id", nullable = false)
    private UUID billId;

    @Column(name = "apt_code", nullable = false, length = 12)
    private String aptCode;

    @Column(name = "amount_paise", nullable = false)
    private Long amountPaise;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;

    @Column(name = "written_off_by", nullable = false)
    private UUID writtenOffBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private ZonedDateTime createdAt = ZonedDateTime.now();

    @Column(name = "reversed_by")
    private UUID reversedBy;

    @Column(name = "reversed_at")
    private ZonedDateTime reversedAt;

    @Column(name = "reversal_reason", length = 500)
    private String reversalReason;
}
