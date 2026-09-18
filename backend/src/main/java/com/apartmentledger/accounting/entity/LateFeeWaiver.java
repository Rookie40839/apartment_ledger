package com.apartmentledger.accounting.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.ZonedDateTime;
import java.util.UUID;

@Getter
@Setter
@Entity
@Table(name = "late_fee_waivers")
public class LateFeeWaiver {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "bill_id", nullable = false)
    private UUID billId;

    @Column(name = "apt_code", nullable = false, length = 12)
    private String aptCode;

    @Column(name = "waived_amount_paise", nullable = false)
    private Long waivedAmountPaise;

    @Column(name = "reason", nullable = false)
    private String reason;

    @Column(name = "waived_by", nullable = false)
    private UUID waivedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private ZonedDateTime createdAt = ZonedDateTime.now();
}
