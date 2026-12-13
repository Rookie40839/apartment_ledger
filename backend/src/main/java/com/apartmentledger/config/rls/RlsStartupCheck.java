package com.apartmentledger.config.rls;

import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Row-level security silently does nothing when the application connects as a superuser or a role
 * with BYPASSRLS, or when a table lost its policy. This refuses to start in that state when
 * enforcement is required: always under the {@code prod} profile, otherwise when
 * {@code app.rls.require-restricted-role=true}. Elsewhere it logs a warning.
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RlsStartupCheck implements ApplicationRunner {

    private static final String ROLE_SQL =
            "SELECT rolsuper OR rolbypassrls FROM pg_roles WHERE rolname = current_user";

    private static final String UNPROTECTED_TABLES_SQL = """
            SELECT DISTINCT c.relname
            FROM pg_class c
            JOIN pg_namespace n ON n.oid = c.relnamespace
            JOIN pg_attribute a ON a.attrelid = c.oid
            WHERE n.nspname = 'public' AND c.relkind = 'r'
              AND a.attname = 'society_id' AND NOT a.attisdropped
              AND c.relname NOT IN ('societies', 'invite_tokens')
              AND NOT (c.relrowsecurity AND c.relforcerowsecurity)
            ORDER BY c.relname
            """;

    private final JdbcTemplate jdbc;
    private final boolean required;

    public RlsStartupCheck(JdbcTemplate jdbc, Environment environment) {
        this.jdbc = jdbc;
        String configured = environment.getProperty("app.rls.require-restricted-role");
        this.required = configured != null
                ? Boolean.parseBoolean(configured)
                : environment.acceptsProfiles(Profiles.of("prod"));
    }

    @Override
    public void run(ApplicationArguments args) {
        StringBuilder problems = new StringBuilder();

        Boolean bypasses = jdbc.queryForObject(ROLE_SQL, Boolean.class);
        if (Boolean.TRUE.equals(bypasses)) {
            problems.append("the database role is a superuser or has BYPASSRLS, so row-level security does nothing; ");
        }

        List<String> unprotected = jdbc.queryForList(UNPROTECTED_TABLES_SQL, String.class);
        if (!unprotected.isEmpty()) {
            problems.append("tables with society_id but no forced RLS policy: ").append(unprotected).append("; ");
        }

        if (problems.length() == 0) {
            log.info("Row-level security check passed");
            return;
        }
        String message = "Row-level security is not enforced: " + problems;
        if (required) {
            throw new IllegalStateException(message
                    + "connect as a non-superuser role without BYPASSRLS (see docs/deployment.md)");
        }
        log.warn("{} (tolerated outside prod; set app.rls.require-restricted-role=true to enforce)", message);
    }
}
