package com.apartmentledger.auth.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "admins")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class Admin {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "full_name", nullable = false, length = 200)
    private String fullName;

    @Column(nullable = false, length = 300, unique = true)
    private String email;

    @Column(nullable = false, length = 15)
    private String mobile;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(nullable = false, length = 30)
    private String role;  // SUPER_ADMIN, ADMIN, ACCOUNTANT, AUDITOR

    @Column(nullable = false, length = 20)
    private String status;  // ACTIVE, INACTIVE, PENDING_APPROVAL, REJECTED

    /** FT5: why an approver rejected the registration. */
    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    /** FT5: who approved or rejected the registration, and when. */
    @Column(name = "decided_by")
    private java.util.UUID decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "reg_lat", precision = 10, scale = 7)
    private java.math.BigDecimal regLat;

    @Column(name = "reg_lng", precision = 10, scale = 7)
    private java.math.BigDecimal regLng;

    @Column(name = "reg_location_accuracy_m")
    private Integer regLocationAccuracyM;

    /** Platform admins approve new societies. Synced at startup from PLATFORM_ADMIN_EMAILS. */
    @Column(name = "is_platform_admin", nullable = false)
    @Builder.Default
    @com.fasterxml.jackson.annotation.JsonIgnore
    private boolean platformAdmin = false;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
