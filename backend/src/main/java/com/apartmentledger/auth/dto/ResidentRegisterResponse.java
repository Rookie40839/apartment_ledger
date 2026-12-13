package com.apartmentledger.auth.dto;

import java.util.UUID;

public record ResidentRegisterResponse(
        UUID residentId,
        String aptCode,
        String email,
        String locationMatch,
        UUID societyId,
        String status   // FT5: ACTIVE, or PENDING_APPROVAL until a society admin approves the registration
) {}
