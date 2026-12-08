package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record OtpLoginRequest(
        @NotBlank String identifier,   // email
        @NotBlank String otp
) {}
