package com.apartmentledger.config.security;

import java.util.List;
import java.util.UUID;

/**
 * Custom authentication principal extracted from JWT.
 * Stored in SecurityContext for downstream service access.
 */
public record ApartmentLedgerPrincipal(
        UUID userId,
        UUID societyId,
        List<String> roles,
        String userType,  // "RESIDENT" or "ADMIN"
        UUID flatId       // nullable - only set for residents
) {
    /**
     * Backward-compatible constructor for 4-argument calls.
     */
    public ApartmentLedgerPrincipal(UUID userId, UUID societyId, String role, String userType) {
        this(userId, societyId, role != null ? List.of(role) : List.of(), userType, null);
    }

    /**
     * Backward-compatible constructor for 4-argument calls with roles list.
     */
    public ApartmentLedgerPrincipal(UUID userId, UUID societyId, List<String> roles, String userType) {
        this(userId, societyId, roles, userType, null);
    }

    /**
     * Convenience: returns the first (primary) role.
     * Used by code that previously read the single-string role field.
     */
    public String role() {
        return roles != null && !roles.isEmpty() ? roles.get(0) : null;
    }

    /**
     * Check whether the principal has the given role.
     */
    public boolean hasRole(String role) {
        return roles != null && roles.contains(role);
    }
}
