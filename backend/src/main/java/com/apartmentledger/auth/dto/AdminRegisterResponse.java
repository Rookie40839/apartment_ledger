package com.apartmentledger.auth.dto;

import java.util.UUID;

public record AdminRegisterResponse(UUID adminId, String email, String role, UUID societyId) {}
