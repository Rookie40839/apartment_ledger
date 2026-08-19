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
@Table(name = "journal_entries")
public class JournalEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "entry_date", nullable = false)
    private LocalDate entryDate;

    @Column(name = "description", nullable = false)
    private String description;

    @Column(name = "debit_account", nullable = false, length = 50)
    private String debitAccount;

    @Column(name = "debit_amount_paise", nullable = false)
    private Long debitAmountPaise;

    @Column(name = "credit_account", nullable = false, length = 50)
    private String creditAccount;

    @Column(name = "credit_amount_paise", nullable = false)
    private Long creditAmountPaise;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private ZonedDateTime createdAt = ZonedDateTime.now();
}
