package com.apartmentledger.operations.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "discussion_replies")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DiscussionReply {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "discussion_id", nullable = false)
    private UUID discussionId;

    @Column(name = "author_id", nullable = false)
    private UUID authorId;

    @Column(name = "author_type", nullable = false)
    private String authorType;

    @Column(name = "body", nullable = false)
    private String body;

    /** Taken down by an admin: kept for the record, hidden from lists. */
    @Builder.Default
    @Column(name = "is_removed", nullable = false)
    private boolean isRemoved = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = OffsetDateTime.now();
        }
    }
}
