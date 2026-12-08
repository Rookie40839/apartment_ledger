package com.apartmentledger.operations.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "notice_acknowledgements")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NoticeAcknowledgement {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "notice_id", nullable = false)
    private UUID noticeId;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "acknowledged_at", nullable = false, updatable = false)
    private OffsetDateTime acknowledgedAt;

    @PrePersist
    protected void onCreate() {
        if (acknowledgedAt == null) {
            acknowledgedAt = OffsetDateTime.now();
        }
    }
}
