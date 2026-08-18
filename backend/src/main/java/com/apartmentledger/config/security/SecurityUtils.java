package com.apartmentledger.config.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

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

    public String getCurrentRole() {
        return getCurrentPrincipal().role();
    }

    public String getCurrentUserType() {
        return getCurrentPrincipal().userType();
    }
}
