package com.apartmentledger.config.rls;

import java.util.UUID;

/**
 * Per-thread row-level-security scope. {@link TenantAwareDataSource} copies it onto every
 * connection as it is checked out of the pool, so the database sees it on every statement.
 *
 * <p>Two scopes exist and they are deliberately separate:
 * <ul>
 *   <li><b>tenant</b> - one society. Set by the JWT filter for authenticated requests and by
 *       background jobs that work society by society.</li>
 *   <li><b>system</b> - sees every society. Only for code that runs before a tenant is known
 *       (login, registration, payment webhooks) or that is genuinely cross-tenant. Entered with
 *       {@link SystemScope}, never by hand.</li>
 * </ul>
 * With neither set the database returns no rows and rejects writes (fail closed).
 */
public final class TenantContext {

    private static final ThreadLocal<UUID> TENANT = new ThreadLocal<>();
    private static final ThreadLocal<Integer> SYSTEM_DEPTH = ThreadLocal.withInitial(() -> 0);

    private TenantContext() {}

    public static void setTenantId(UUID societyId) {
        TENANT.set(societyId);
    }

    /** Convenience for call sites that hold the id as a string. */
    public static void setTenantId(String societyId) {
        TENANT.set(societyId == null || societyId.isBlank() ? null : UUID.fromString(societyId));
    }

    public static UUID tenantId() {
        return TENANT.get();
    }

    /** Clears the tenant only; an enclosing system scope is left alone. */
    public static void clear() {
        TENANT.remove();
    }

    static void enterSystemScope() {
        SYSTEM_DEPTH.set(SYSTEM_DEPTH.get() + 1);
    }

    static void exitSystemScope() {
        int depth = SYSTEM_DEPTH.get() - 1;
        if (depth <= 0) {
            SYSTEM_DEPTH.remove();
        } else {
            SYSTEM_DEPTH.set(depth);
        }
    }

    public static boolean isSystemScope() {
        return SYSTEM_DEPTH.get() > 0;
    }
}
