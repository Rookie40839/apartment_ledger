package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record SocietyRegisterRequest(
        @NotBlank @Size(max = 200) String name,
        @NotBlank @Size(max = 300) String addressStreet,
        @NotBlank @Size(max = 100) String addressCity,
        @NotBlank @Size(max = 100) String addressState,
        @NotBlank @Size(min = 6, max = 6) String addressPin,
        @NotNull BigDecimal lat,
        @NotNull BigDecimal lng,
        Integer locationAccuracyM,
        @Min(1) int flatCountApprox,
        // Founding admin fields
        @NotBlank @Size(max = 200) String adminName,
        @NotBlank @Email @Size(max = 300) String adminEmail,
        @NotBlank @Size(max = 15) String adminMobile,
        @NotBlank @Size(min = 8) String adminPassword,
        String emailVerificationToken    // from /auth/otp/verify (purpose REGISTRATION) for adminEmail
) {
    public SocietyRegisterRequest {
        adminEmail = com.apartmentledger.common.Emails.normalize(adminEmail);
    }
}
