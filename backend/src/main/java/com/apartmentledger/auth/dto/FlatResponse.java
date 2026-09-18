package com.apartmentledger.auth.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record FlatResponse(
        UUID id,
        String flatNumber,
        String block,
        Integer floor,
        String status,
        Instant createdAt,
        List<FlatResidentSummary> residents
) {
    // Admin's Flat Management screen previously had no way to show who lives where —
    // Resident.flatId existed in the DB all along, but FlatResponse never surfaced it.
    public record FlatResidentSummary(
            UUID id,
            String fullName,
            String email,
            String aptCode,
            String ownershipType,
            String status
    ) {}
}
