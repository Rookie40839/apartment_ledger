package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.*;

public record AdminRegisterRequest(
        @NotBlank String token,
        @NotBlank @Size(max = 200) String fullName,
        @Email @Size(max = 300) String email,             // optional; when sent it must be the invite's own email (W6)
        @NotBlank @Size(max = 15) String mobile,
        @NotBlank @Size(min = 8) String password,
        String mobileVerificationToken,  // Firebase phone-auth ID token; required only when SMS verification is on
        String emailVerificationToken,   // from /auth/otp/verify (purpose REGISTRATION) for this email
        // FT5: where the admin registered from. Missing, inaccurate or far away means approval first.
        java.math.BigDecimal lat,
        java.math.BigDecimal lng,
        Integer locationAccuracyM
) {
    public AdminRegisterRequest {
        email = com.apartmentledger.common.Emails.normalize(email);
    }
}
