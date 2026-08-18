package com.apartmentledger.auth.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "invite_tokens")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class InviteToken {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "flat_id")
    private UUID flatId;

    @Column(name = "target_role", nullable = false, length = 30)
    private String targetRole;

    @Column(name = "pre_assigned_apt_code", length = 12)
    private String preAssignedAptCode;

    @Column(nullable = false, length = 300)
    private String email;

    @Column(name = "token_hash", nullable = false, length = 255, unique = true)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private Boolean used;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
