package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record OtpLoginRequest(
        @NotBlank String identifier,   // email
        @NotBlank String otp
) {
    public OtpLoginRequest {
        identifier = com.apartmentledger.common.Emails.normalize(identifier);
    }
}
