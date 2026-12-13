package com.apartmentledger.auth.dto;

import java.util.UUID;

public record SocietyRegisterResponse(
        UUID societyId,
        String societyName,
        String aptCodePrefix,
        UUID adminId,
        String adminEmail,
        String status   // FT5: ACTIVE, or PENDING_APPROVAL until a platform admin approves the society
) {}
