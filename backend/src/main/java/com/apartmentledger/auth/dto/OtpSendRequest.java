package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record OtpSendRequest(
        @NotBlank String identifier,   // email or mobile
        @NotBlank String purpose        // LOGIN, REGISTRATION, CHANGE_PASSWORD
) {}
