package com.apartmentledger.auth.dto;

import java.util.UUID;

/** status (FT5): ACTIVE, or PENDING_APPROVAL until a society admin approves the registration. */
public record AdminRegisterResponse(UUID adminId, String email, String role, UUID societyId, String status) {}
