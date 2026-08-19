package com.apartmentledger.operations.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "elections")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Election {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "description")
    private String description;

    @Column(name = "nomination_start_date")
    private OffsetDateTime nominationStartDate;

    @Column(name = "nomination_end_date")
    private OffsetDateTime nominationEndDate;

    @Column(name = "voting_start_date")
    private OffsetDateTime votingStartDate;

    @Column(name = "voting_end_date")
    private OffsetDateTime votingEndDate;

    @Column(name = "status", nullable = false)
    private String status; // DRAFT, NOMINATION_OPEN, VOTING_OPEN, CLOSED

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = OffsetDateTime.now();
        }
        if (status == null) {
            status = "DRAFT";
        }
    }
}
