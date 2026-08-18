package com.apartmentledger.auth.dto;

import java.util.UUID;

public record SocietyRegisterResponse(
        UUID societyId,
        String societyName,
        String aptCodePrefix,
        UUID adminId,
        String adminEmail
) {}
