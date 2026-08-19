package com.apartmentledger.operations.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "notices")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Notice {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "body", nullable = false)
    private String body;

    @Column(name = "attachment_s3_key")
    private String attachmentS3Key;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    @Column(name = "is_urgent", nullable = false)
    private boolean isUrgent;

    @Column(name = "is_archived", nullable = false)
    private boolean isArchived;

    @Column(name = "posted_by", nullable = false)
    private UUID postedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = OffsetDateTime.now();
        }
    }
}
