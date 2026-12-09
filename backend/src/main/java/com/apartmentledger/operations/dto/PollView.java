package com.apartmentledger.operations.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A poll as shown to one caller. [votes] and [totalVotes] are null when the caller may not see results yet
 * (a resident whose flat has not voted, on a poll that is still open).
 */
public record PollView(
        UUID id,
        String title,
        String description,
        boolean open,
        OffsetDateTime expiresAt,
        OffsetDateTime createdAt,
        boolean hasVoted,
        Integer totalVotes,
        List<Option> options) {

    public record Option(UUID id, String text, Integer votes) {}
}
