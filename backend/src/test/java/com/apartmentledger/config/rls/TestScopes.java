package com.apartmentledger.config.rls;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Integration-test helpers for the row-level-security scope. Production code enters system scope
 * only through {@link SystemScope}; tests need it directly to seed rows for several societies.
 */
public final class TestScopes {

    private TestScopes() {}

    /** Runs as system scope: sees and writes every society, like login or a webhook. */
    public static <T> T asSystem(Supplier<T> work) {
        TenantContext.enterSystemScope();
        try {
            return work.get();
        } finally {
            TenantContext.exitSystemScope();
        }
    }

    public static void asSystem(Runnable work) {
        asSystem(() -> {
            work.run();
            return null;
        });
    }

    /** Runs as one society, like an authenticated request. */
    public static <T> T asTenant(UUID societyId, Supplier<T> work) {
        UUID previous = TenantContext.tenantId();
        TenantContext.setTenantId(societyId);
        try {
            return work.get();
        } finally {
            TenantContext.setTenantId(previous);
        }
    }
}
