package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;

public record ResidentRegisterRequest(
        @NotBlank String token,
        @NotBlank @Size(max = 200) String fullName,
        @Email @Size(max = 300) String email,             // optional; when sent it must be the invite's own email (W6)
        @NotBlank @Size(max = 15) String mobile,
        @NotBlank @Size(min = 8) String password,
        @NotBlank @Size(max = 20) String ownershipType,   // OWNER, TENANT, FAMILY
        @NotNull LocalDate moveInDate,
        BigDecimal lat,
        BigDecimal lng,
        Integer locationAccuracyM,
        String mobileVerificationToken,  // Firebase phone-auth ID token; required only when SMS verification is on
        String emailVerificationToken    // from /auth/otp/verify (purpose REGISTRATION) for this email
) {
    public ResidentRegisterRequest {
        email = com.apartmentledger.common.Emails.normalize(email);
    }
}
