package com.apartmentledger.accounting.entity;

import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.ZonedDateTime;
import java.util.UUID;

@Data
@Entity
@Table(name = "recurring_expense_templates")
public class RecurringExpenseTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    @Column(name = "title", nullable = false, length = 100)
    private String title;

    @Column(name = "description", length = 300)
    private String description;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @Column(name = "vendor_name", length = 100)
    private String vendorName;

    @Column(name = "cron_expression", nullable = false, length = 50)
    private String cronExpression; // E.g. "0 0 1 * *" for 1st of every month

    @Column(name = "next_run_at")
    private ZonedDateTime nextRunAt;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    /** The admin who set it up, and the author of its expenses. Null only where the society had no SUPER_ADMIN. */
    @Column(name = "created_by")
    private UUID createdBy;

    /** Nights in a row the job could not post it. At 3 the template is switched off. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "failed_nights", nullable = false)
    private int failedNights;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "last_failed_on")
    private java.time.LocalDate lastFailedOn;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private ZonedDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private ZonedDateTime updatedAt;
}
