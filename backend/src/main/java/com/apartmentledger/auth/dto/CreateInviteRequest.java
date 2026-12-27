package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.*;

public record CreateInviteRequest(
        @NotBlank @Email @Size(max = 300) String email,
        @NotBlank String targetRole,  // RESIDENT, ADMIN, ACCOUNTANT, AUDITOR
        java.util.UUID flatId         // Required for RESIDENT invites
) {
    public CreateInviteRequest {
        email = com.apartmentledger.common.Emails.normalize(email);
    }
}
