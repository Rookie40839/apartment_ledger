package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record OtpVerifyRequest(
        @NotBlank String identifier,
        @NotBlank String purpose,
        @NotBlank String otp
) {
    public OtpVerifyRequest {
        identifier = com.apartmentledger.common.Emails.normalize(identifier);
    }
}
