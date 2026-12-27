package com.apartmentledger.operations.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "meetings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Meeting {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "scheduled_at", nullable = false)
    private OffsetDateTime scheduledAt;

    @Column(name = "venue")
    private String venue;

    @Column(name = "agenda")
    private String agenda;

    @Column(name = "minutes_s3_key")
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String minutesS3Key;

    /** MT-004: minutes are fetched through GET /community/meetings/{id}/minutes-url. */
    @com.fasterxml.jackson.annotation.JsonProperty("hasMinutes")
    public boolean hasMinutes() {
        return minutesS3Key != null && !minutesS3Key.isBlank();
    }

    /** The caller's own reply, filled in for a resident's list of meetings only. */
    @Transient
    private String myRsvp;

    @Column(name = "scheduled_by", nullable = false)
    private UUID scheduledBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = OffsetDateTime.now();
        }
    }
}
