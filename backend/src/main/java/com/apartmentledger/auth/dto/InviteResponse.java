package com.apartmentledger.auth.dto;

import java.time.Instant;
import java.util.UUID;

public record InviteResponse(
        UUID id,
        String email,
        String targetRole,
        UUID flatId,
        String flatNumber,
        String preAssignedAptCode,
        String rawToken,        // Only returned on creation, null on list
        String inviteUrl,       // Only returned on creation, null on list
        boolean used,
        Instant expiresAt,
        Instant createdAt
) {}
