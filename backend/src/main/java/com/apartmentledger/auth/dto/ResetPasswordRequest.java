package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(
        @NotBlank @Email String email,
        @NotBlank String otp,
        @NotBlank @Size(min = 8) String newPassword
) {
    public ResetPasswordRequest {
        email = com.apartmentledger.common.Emails.normalize(email);
    }
}
