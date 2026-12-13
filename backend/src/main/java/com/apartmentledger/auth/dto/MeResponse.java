package com.apartmentledger.auth.dto;

import java.util.UUID;

/**
 * FT6: the signed-in user's own details for the Profile screen. aptCode and flatLabel are set for
 * residents only.
 */
public record MeResponse(
        UUID userId,
        String userType,
        String role,
        String fullName,
        String email,
        String mobile,
        String aptCode,
        String flatLabel,
        UUID societyId,
        String societyName
) {}
