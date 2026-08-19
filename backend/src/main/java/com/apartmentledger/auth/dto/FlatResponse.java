package com.apartmentledger.auth.dto;

import java.time.Instant;
import java.util.UUID;

public record FlatResponse(
        UUID id,
        String flatNumber,
        String block,
        Integer floor,
        String status,
        Instant createdAt
) {}
