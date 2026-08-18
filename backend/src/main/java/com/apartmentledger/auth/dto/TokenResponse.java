package com.apartmentledger.auth.dto;

import java.util.UUID;

public record TokenResponse(
        String accessToken,
        String refreshToken,
        String role,
        String userType,
        UUID societyId
) {}
