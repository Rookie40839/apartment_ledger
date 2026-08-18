package com.apartmentledger.config.security;

import java.util.UUID;

/**
 * Custom authentication principal extracted from JWT.
 * Stored in SecurityContext for downstream service access.
 */
public record ApartmentLedgerPrincipal(
        UUID userId,
        UUID societyId,
        String role,
        String userType  // "RESIDENT" or "ADMIN"
) {
}
