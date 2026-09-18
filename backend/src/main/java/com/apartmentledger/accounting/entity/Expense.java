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
@Table(name = "expenses")
public class Expense {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    @Column(name = "expense_date", nullable = false)
    private LocalDate expenseDate;

    @Column(name = "amount_paise", nullable = false)
    private Long amountPaise;

    @Column(name = "vendor", length = 200)
    private String vendor;

    @Column(name = "description", nullable = false)
    private String description;

    @Column(name = "invoice_s3_key", length = 500)
    private String invoiceS3Key;

    @Column(name = "is_recurring", nullable = false)
    private Boolean isRecurring = false;

    @Column(name = "recurring_template_id")
    private UUID recurringTemplateId;

    @Column(name = "deleted", nullable = false)
    private Boolean deleted = false;

    @Column(name = "reversal_ledger_entry_id")
    private UUID reversalLedgerEntryId;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private ZonedDateTime createdAt = ZonedDateTime.now();

    @Transient
    private Boolean warningBudgetExceeded = false;
}
