package com.apartmentledger.sales;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.*;

/** A "Book a demo" enquiry from the public website. */
@Entity
@Table(name = "demo_requests")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class DemoRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 20)
    private String mobile;

    @Column(name = "society_name", nullable = false, length = 150)
    private String societyName;

    @Column(nullable = false, length = 80)
    private String city;

    @Column(name = "flat_count", nullable = false)
    private int flatCount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
}
