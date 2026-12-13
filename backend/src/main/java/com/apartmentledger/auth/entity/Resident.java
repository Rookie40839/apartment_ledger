package com.apartmentledger.auth.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "residents")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class Resident {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "flat_id", nullable = false)
    private UUID flatId;

    @Column(name = "apt_code", nullable = false, length = 12, unique = true)
    private String aptCode;

    @Column(name = "full_name", nullable = false, length = 200)
    private String fullName;

    @Column(nullable = false, length = 300)
    private String email;

    @Column(nullable = false, length = 15)
    private String mobile;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "ownership_type", nullable = false, length = 20)
    private String ownershipType;  // OWNER, TENANT, FAMILY

    @Column(name = "move_in_date", nullable = false)
    private LocalDate moveInDate;

    @Column(nullable = false, length = 20)
    private String status;  // ACTIVE, INACTIVE

    @Column(name = "reg_lat", precision = 10, scale = 7)
    private BigDecimal regLat;

    @Column(name = "reg_lng", precision = 10, scale = 7)
    private BigDecimal regLng;

    @Column(name = "reg_location_accuracy_m")
    private Integer regLocationAccuracyM;

    @Column(name = "reg_location_match", length = 10)
    private String regLocationMatch;  // GREEN, YELLOW, RED

    /** FT5: why an approver rejected the registration. */
    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    /** FT5: who approved or rejected the registration, and when. */
    @Column(name = "decided_by")
    private java.util.UUID decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
