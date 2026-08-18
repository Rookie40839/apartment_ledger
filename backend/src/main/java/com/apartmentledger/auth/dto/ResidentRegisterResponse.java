package com.apartmentledger.auth.dto;

import java.util.UUID;

public record ResidentRegisterResponse(
        UUID residentId,
        String aptCode,
        String email,
        String locationMatch,
        UUID societyId
) {}
