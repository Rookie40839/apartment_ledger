package com.apartmentledger.ads;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.*;

/** DS2: a house ad. A null [societyId] shows it to every society. */
@Entity
@Table(name = "ads")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Ad {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id")
    private UUID societyId;

    @Column(nullable = false, length = 80)
    private String title;

    @Column(length = 200)
    private String body;

    @Column(name = "image_s3_key")
    private String imageS3Key;

    @Column(name = "link_url", nullable = false, length = 500)
    private String linkUrl;

    @Column(nullable = false, length = 10)
    private String placement;

    @Column(name = "starts_on", nullable = false)
    private LocalDate startsOn;

    @Column(name = "ends_on", nullable = false)
    private LocalDate endsOn;

    @Column(nullable = false)
    private boolean active;

    @Column(nullable = false)
    private int weight;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
