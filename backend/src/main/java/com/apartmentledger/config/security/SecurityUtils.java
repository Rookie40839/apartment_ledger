package com.apartmentledger.config.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Utility to extract the current authenticated principal from SecurityContext.
 * Used by all service layers to get societyId (never from request params).
 */
@Component
public class SecurityUtils {

    public ApartmentLedgerPrincipal getCurrentPrincipal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof ApartmentLedgerPrincipal principal) {
            return principal;
        }
        throw new IllegalStateException("No authenticated principal found in SecurityContext");
    }

    public UUID getCurrentUserId() {
        return getCurrentPrincipal().userId();
    }

    public UUID getCurrentSocietyId() {
        return getCurrentPrincipal().societyId();
    }

    /**
     * Returns the primary (first) role. For backward compatibility.
     */
    public String getCurrentRole() {
        return getCurrentPrincipal().role();
    }

    /**
     * Returns all roles from the JWT.
     */
    public List<String> getCurrentRoles() {
        return getCurrentPrincipal().roles();
    }

    public String getCurrentUserType() {
        return getCurrentPrincipal().userType();
    }

    public void validateSocietyAccess(UUID requestedSocietyId) {
        if (requestedSocietyId != null && !requestedSocietyId.equals(getCurrentSocietyId())) {
            throw new com.apartmentledger.common.exception.ForbiddenException("Access denied: society mismatch");
        }
    }

    public static void validateSocietyAccess(ApartmentLedgerPrincipal principal, UUID requestedSocietyId) {
        if (requestedSocietyId != null && principal != null && !requestedSocietyId.equals(principal.societyId())) {
            throw new com.apartmentledger.common.exception.ForbiddenException("Access denied: society mismatch");
        }
    }
}
