package com.apartmentledger.auth.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "societies")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class Society {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "apt_code_prefix", nullable = false, length = 3, unique = true)
    private String aptCodePrefix;

    @Column(name = "last_apt_code_seq", nullable = false)
    private Long lastAptCodeSeq;

    @Column(name = "last_ticket_seq", nullable = false)
    private Integer lastTicketSeq;

    @Column(name = "address_street", nullable = false, length = 300)
    private String addressStreet;

    @Column(name = "address_city", nullable = false, length = 100)
    private String addressCity;

    @Column(name = "address_state", nullable = false, length = 100)
    private String addressState;

    @Column(name = "address_pin", nullable = false, length = 6)
    private String addressPin;

    @Column(nullable = false, precision = 10, scale = 7)
    private BigDecimal lat;

    @Column(nullable = false, precision = 10, scale = 7)
    private BigDecimal lng;

    @Column(name = "location_accuracy_m")
    private Integer locationAccuracyM;

    @Column(name = "flat_count_approx", nullable = false)
    private Integer flatCountApprox;

    @Column(nullable = false, length = 20)
    private String status;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
