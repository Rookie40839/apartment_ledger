package com.apartmentledger.operations.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Entity
@Table(name = "poll_options")
@Getter
@Setter
@NoArgsConstructor
public class PollOption {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "poll_id", nullable = false)
    private UUID pollId;

    @Column(name = "text", nullable = false, length = 200)
    private String text;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 0;

    @Column(name = "vote_count", nullable = false)
    private int voteCount = 0;
}
