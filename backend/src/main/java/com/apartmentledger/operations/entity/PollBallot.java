package com.apartmentledger.operations.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Records that a flat has voted in a poll. It deliberately does not say which option was chosen. */
@Entity
@Table(name = "poll_ballots")
@Getter
@Setter
@NoArgsConstructor
public class PollBallot {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "poll_id", nullable = false)
    private UUID pollId;

    @Column(name = "flat_id", nullable = false)
    private UUID flatId;

    @Column(name = "voted_at", nullable = false)
    private OffsetDateTime votedAt = OffsetDateTime.now();
}
