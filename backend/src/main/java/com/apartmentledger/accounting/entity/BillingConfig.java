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
@Table(name = "billing_config")
public class BillingConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false, unique = true)
    private UUID societyId;

    @Column(name = "default_maintenance_paise", nullable = false)
    private Long defaultMaintenancePaise = 0L;

    @Column(name = "due_day_of_month", nullable = false)
    private Integer dueDayOfMonth = 10;

    @Column(name = "late_fee_type", nullable = false)
    private String lateFeeType = "FLAT"; // FLAT, PERCENTAGE

    @Column(name = "late_fee_value_paise")
    private Long lateFeeValuePaise;

    @Column(name = "late_fee_effective_from")
    private LocalDate lateFeeEffectiveFrom;

    @Column(name = "updated_at", nullable = false)
    private ZonedDateTime updatedAt = ZonedDateTime.now();

    @PreUpdate
    protected void onUpdate() {
        updatedAt = ZonedDateTime.now();
    }
}
