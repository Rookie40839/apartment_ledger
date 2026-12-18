package com.apartmentledger.accounting.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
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

    /** Paise when the type is FLAT; basis points when it is PERCENTAGE (1% = 100). Null or 0: no late fee. */
    @Schema(description = "FLAT: the fee in paise. PERCENTAGE: basis points of the part of the bill still unpaid, "
            + "earlier late fees not included, so 1% = 100 and 2.5% = 250 (at most 10000). Null or 0: no late fee.")
    @Column(name = "late_fee_value_paise")
    private Long lateFeeValuePaise;

    /** Bills due before this date never get a late fee. Set to today when a fee is first turned on without it. */
    @Schema(description = "Bills due before this date never get a late fee. Set to today (IST) when a late fee is "
            + "first turned on without a date.")
    @Column(name = "late_fee_effective_from")
    private LocalDate lateFeeEffectiveFrom;

    @Column(name = "updated_at", nullable = false)
    private ZonedDateTime updatedAt = ZonedDateTime.now();

    /** Only in the answer to a save: something the server decided that the admin should know. */
    @Transient
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String message;

    @PreUpdate
    protected void onUpdate() {
        updatedAt = ZonedDateTime.now();
    }
}
