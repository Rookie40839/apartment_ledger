package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.*;

public record AdminRegisterRequest(
        @NotBlank String token,
        @NotBlank String fullName,
        @NotBlank @Email String email,
        @NotBlank String mobile,
        @NotBlank @Size(min = 8) String password,
        String mobileVerificationToken,  // Firebase phone-auth ID token; required only when SMS verification is on
        String emailVerificationToken    // from /auth/otp/verify (purpose REGISTRATION) for this email
) {
    public AdminRegisterRequest {
        email = com.apartmentledger.common.Emails.normalize(email);
    }
}
