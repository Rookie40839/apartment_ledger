package com.apartmentledger.config.rls;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.zaxxer.hikari.HikariDataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.util.StreamUtils;

/**
 * Runs against a real PostgreSQL, because row-level security cannot be tested with mocks.
 * Skipped unless RLS_IT_URL (a jdbc url to the server's maintenance database), RLS_IT_ADMIN_USER
 * and RLS_IT_ADMIN_PASSWORD are set; the backend-rls workflow sets them. The admin must be a
 * superuser: it creates a scratch database, applies every Flyway migration as the table owner,
 * and creates the restricted role the application is meant to use.
 */
class RlsDatabaseIT {

    private static final String DB = "al_rls_it";
    private static final String APP_ROLE = "al_app_it";
    private static final String APP_PASSWORD = "al_app_it_pw";

    private static String serverUrl;
    private static String adminUser;
    private static String adminPassword;
    private static String dbUrl;

    private static final UUID SOCIETY_A = UUID.randomUUID();
    private static final UUID SOCIETY_B = UUID.randomUUID();

    private HikariDataSource pool;

    @BeforeAll
    static void createDatabaseAndApplyMigrations() throws Exception {
        serverUrl = System.getenv("RLS_IT_URL");
        adminUser = System.getenv("RLS_IT_ADMIN_USER");
        adminPassword = System.getenv("RLS_IT_ADMIN_PASSWORD");
        assumeTrue(serverUrl != null && adminUser != null && adminPassword != null,
                "RLS_IT_* not set; skipping real-database RLS tests");

        String base = serverUrl.substring(0, serverUrl.lastIndexOf('/'));
        dbUrl = base + "/" + DB;

        try (Connection c = java.sql.DriverManager.getConnection(serverUrl, adminUser, adminPassword);
             Statement s = c.createStatement()) {
            s.execute("DROP DATABASE IF EXISTS " + DB + " WITH (FORCE)");
            s.execute("CREATE DATABASE " + DB);
            s.execute("DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '" + APP_ROLE + "') "
                    + "THEN CREATE ROLE " + APP_ROLE + " LOGIN PASSWORD '" + APP_PASSWORD
                    + "' NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE; END IF; END $$");
        }

        // Every migration, as the owner, on an empty database. This is also the only place that
        // proves the whole V1..latest chain applies from scratch.
        Flyway.configure().dataSource(dbUrl, adminUser, adminPassword)
                .locations("classpath:db/migration").load().migrate();

        try (Connection c = java.sql.DriverManager.getConnection(dbUrl, adminUser, adminPassword);
             Statement s = c.createStatement()) {
            s.execute("CREATE TABLE rls_probe (id serial PRIMARY KEY, society_id uuid NOT NULL, note text)");
            // Re-run the policy migration so it also covers the probe table.
            String v23 = StreamUtils.copyToString(
                    new ClassPathResource("db/migration/V23__enforce_tenant_isolation.sql").getInputStream(),
                    StandardCharsets.UTF_8);
            s.execute(v23);
            s.execute("GRANT USAGE ON SCHEMA public TO " + APP_ROLE);
            s.execute("GRANT ALL ON ALL TABLES IN SCHEMA public TO " + APP_ROLE);
            s.execute("GRANT ALL ON ALL SEQUENCES IN SCHEMA public TO " + APP_ROLE);
        }
    }

    /** A pool of exactly one connection, so reuse (and any scope leak) is guaranteed to be tested. */
    private JdbcTemplate appTemplate() {
        pool = new HikariDataSource();
        pool.setJdbcUrl(dbUrl);
        pool.setUsername(APP_ROLE);
        pool.setPassword(APP_PASSWORD);
        pool.setMaximumPoolSize(1);
        return new JdbcTemplate(new TenantAwareDataSource(pool));
    }

    @AfterEach
    void cleanUp() throws SQLException {
        TenantContext.clear();
        while (TenantContext.isSystemScope()) {
            TenantContext.exitSystemScope();
        }
        if (pool != null) {
            pool.close();
        }
        if (dbUrl != null) {
            try (Connection c = java.sql.DriverManager.getConnection(dbUrl, adminUser, adminPassword);
                 Statement s = c.createStatement()) {
                s.execute("TRUNCATE rls_probe");
            }
        }
    }

    private void insertAs(JdbcTemplate jdbc, UUID tenant, UUID rowSociety, String note) {
        TenantContext.setTenantId(tenant);
        jdbc.update("INSERT INTO rls_probe (society_id, note) VALUES (?, ?)", rowSociety, note);
        TenantContext.clear();
    }

    private int countVisible(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT count(*) FROM rls_probe", Integer.class);
    }

    @Test
    void applicationRoleIsNotPrivileged() {
        JdbcTemplate jdbc = appTemplate();
        Boolean privileged = jdbc.queryForObject(
                "SELECT rolsuper OR rolbypassrls FROM pg_roles WHERE rolname = current_user", Boolean.class);
        assertFalse(privileged);
    }

    @Test
    void noScopeSeesNothingAndCannotWrite() {
        JdbcTemplate jdbc = appTemplate();
        insertAs(jdbc, SOCIETY_A, SOCIETY_A, "a1");

        assertEquals(0, countVisible(jdbc));
        assertThrows(Exception.class,
                () -> jdbc.update("INSERT INTO rls_probe (society_id, note) VALUES (?, 'x')", SOCIETY_A));
    }

    @Test
    void tenantSeesOnlyItsOwnRows() {
        JdbcTemplate jdbc = appTemplate();
        insertAs(jdbc, SOCIETY_A, SOCIETY_A, "a1");
        insertAs(jdbc, SOCIETY_B, SOCIETY_B, "b1");
        insertAs(jdbc, SOCIETY_B, SOCIETY_B, "b2");

        TenantContext.setTenantId(SOCIETY_A);
        assertEquals(List.of("a1"), jdbc.queryForList("SELECT note FROM rls_probe", String.class));
        TenantContext.setTenantId(SOCIETY_B);
        assertEquals(2, countVisible(jdbc));
    }

    @Test
    void tenantCannotWriteRowsForAnotherSociety() {
        JdbcTemplate jdbc = appTemplate();
        TenantContext.setTenantId(SOCIETY_A);
        assertThrows(Exception.class,
                () -> jdbc.update("INSERT INTO rls_probe (society_id, note) VALUES (?, 'sneaky')", SOCIETY_B));
    }

    @Test
    void tenantCannotUpdateOrDeleteAnotherSocietysRows() {
        JdbcTemplate jdbc = appTemplate();
        insertAs(jdbc, SOCIETY_B, SOCIETY_B, "b1");

        TenantContext.setTenantId(SOCIETY_A);
        assertEquals(0, jdbc.update("UPDATE rls_probe SET note = 'hacked'"));
        assertEquals(0, jdbc.update("DELETE FROM rls_probe"));

        TenantContext.setTenantId(SOCIETY_B);
        assertEquals(List.of("b1"), jdbc.queryForList("SELECT note FROM rls_probe", String.class));
    }

    @Test
    void systemScopeSeesEverySociety() {
        JdbcTemplate jdbc = appTemplate();
        insertAs(jdbc, SOCIETY_A, SOCIETY_A, "a1");
        insertAs(jdbc, SOCIETY_B, SOCIETY_B, "b1");

        TenantContext.enterSystemScope();
        assertEquals(2, countVisible(jdbc));
        TenantContext.exitSystemScope();
        assertEquals(0, countVisible(jdbc));
    }

    @Test
    void scopeDoesNotLeakToTheNextBorrowerOfTheSameConnection() {
        JdbcTemplate jdbc = appTemplate();
        insertAs(jdbc, SOCIETY_A, SOCIETY_A, "a1");

        TenantContext.setTenantId(SOCIETY_A);
        assertEquals(1, countVisible(jdbc));
        TenantContext.clear();
        // The pool has one connection, so this is the same physical connection that just ran as A.
        assertEquals(0, countVisible(jdbc));

        TenantContext.enterSystemScope();
        assertEquals(1, countVisible(jdbc));
        TenantContext.exitSystemScope();
        assertEquals(0, countVisible(jdbc));
    }

    @Test
    void everyTenantTableHasForcedRowLevelSecurity() {
        JdbcTemplate jdbc = appTemplate();
        List<String> unprotected = jdbc.queryForList("""
                SELECT DISTINCT c.relname FROM pg_class c
                JOIN pg_namespace n ON n.oid = c.relnamespace
                JOIN pg_attribute a ON a.attrelid = c.oid
                WHERE n.nspname = 'public' AND c.relkind = 'r' AND a.attname = 'society_id'
                  AND NOT a.attisdropped AND c.relname NOT IN ('societies', 'invite_tokens')
                  AND NOT (c.relrowsecurity AND c.relforcerowsecurity)
                """, String.class);
        assertTrue(unprotected.isEmpty(), "tables without forced RLS: " + unprotected);
    }

    @Test
    void startupCheckAcceptsTheRestrictedRole() {
        JdbcTemplate jdbc = appTemplate();
        MockEnvironment env = new MockEnvironment().withProperty("app.rls.require-restricted-role", "true");
        new RlsStartupCheck(jdbc, env).run(null);
    }

    @Test
    void startupCheckRejectsASuperuserWhenRequired() {
        DriverManagerDataSource admin = new DriverManagerDataSource(dbUrl, adminUser, adminPassword);
        MockEnvironment env = new MockEnvironment().withProperty("app.rls.require-restricted-role", "true");
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> new RlsStartupCheck(new JdbcTemplate(admin), env).run(null));
        assertTrue(e.getMessage().contains("superuser"));
    }

    @Test
    void startupCheckOnlyWarnsWhenNotRequired() {
        DriverManagerDataSource admin = new DriverManagerDataSource(dbUrl, adminUser, adminPassword);
        MockEnvironment env = new MockEnvironment().withProperty("app.rls.require-restricted-role", "false");
        new RlsStartupCheck(new JdbcTemplate(admin), env).run(null);
    }
}
