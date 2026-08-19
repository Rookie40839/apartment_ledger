package com.apartmentledger.config;

import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.springframework.stereotype.Component;

@Component
public class TenantStatementInspector implements StatementInspector {
    
    private static final ThreadLocal<String> currentTenant = new ThreadLocal<>();

    public static void setTenantId(String tenantId) {
        currentTenant.set(tenantId);
    }

    public static void clear() {
        currentTenant.remove();
    }

    @Override
    public String inspect(String sql) {
        String tenantId = currentTenant.get();
        if (tenantId != null && !tenantId.isEmpty()) {
            // Note: In a real production app, setting a session variable on every query 
            // is inefficient. It's better to use ConnectionProvider or intercept transaction begin.
            // But for RLS demonstration per query, we can prepend the SET statement for Postgres:
            return "SET LOCAL app.current_society_id = '" + tenantId + "'; " + sql;
        }
        return sql;
    }
}
