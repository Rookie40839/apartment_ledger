package com.apartmentledger.auth.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "flats")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class Flat {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "flat_number", nullable = false, length = 20)
    private String flatNumber;

    @Column(length = 10)
    private String block;

    private Integer floor;

    @Column(nullable = false, length = 20)
    private String status;  // OCCUPIED, VACANT, PARTIAL

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** "B-101", or just the number without a block or when it already starts with it. Not a getter: never in the JSON. */
    public String label() {
        String b = block == null ? "" : block.trim();
        return b.isEmpty() || flatNumber.toUpperCase().startsWith(b.toUpperCase() + "-") ? flatNumber : b + "-" + flatNumber;
    }
}
