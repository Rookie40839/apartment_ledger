package com.apartmentledger.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.apartmentledger.support.PostgresRedisIT;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;

/**
 * FX4: the migration that makes emails unique (case-insensitive, across residents and admins) must
 * stop with a readable list when duplicates exist, and apply on clean data. Each test migrates its
 * own fresh database to just before that migration, seeds it, then runs the rest.
 */
class EmailUniquenessMigrationIT extends PostgresRedisIT {

    /** The last migration before the email-uniqueness one. */
    private static final String BEFORE = "27";

    @Test
    void stopsAndListsTheDuplicatesWhenTwoAccountsShareAnEmail() throws Exception {
        String url = freshDatabase();
        flyway(url, BEFORE).migrate();
        try (Connection c = DriverManager.getConnection(url, ownerUser(), ownerPassword());
             Statement s = c.createStatement()) {
            UUID society = seedSociety(s);
            seedAdmin(s, society, "Dup.Person@Example.com");
            seedResident(s, society, "  dup.person@example.com ");
        }

        FlywayException e = assertThrows(FlywayException.class, () -> flyway(url, null).migrate());
        assertTrue(e.getMessage().contains("dup.person@example.com"), e.getMessage());
    }

    @Test
    void lowerCasesEmailsAndAddsTheIndexesOnCleanData() throws Exception {
        String url = freshDatabase();
        flyway(url, BEFORE).migrate();
        try (Connection c = DriverManager.getConnection(url, ownerUser(), ownerPassword());
             Statement s = c.createStatement()) {
            UUID society = seedSociety(s);
            seedAdmin(s, society, " Boss@Example.COM");
            seedResident(s, society, "resident@example.com");
        }

        flyway(url, null).migrate();

        try (Connection c = DriverManager.getConnection(url, ownerUser(), ownerPassword());
             Statement s = c.createStatement()) {
            try (ResultSet rs = s.executeQuery("SELECT email FROM admins")) {
                rs.next();
                assertEquals("boss@example.com", rs.getString(1));
            }
            try (ResultSet rs = s.executeQuery(
                    "SELECT count(*) FROM pg_indexes WHERE indexname IN ('admins_lower_email_key', 'residents_lower_email_key')")) {
                rs.next();
                assertEquals(2, rs.getInt(1));
            }
        }
    }

    // --- helpers ---

    private static String freshDatabase() throws Exception {
        String name = "mig_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        try (Connection c = ownerConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE DATABASE " + name);
        }
        return jdbcUrlFor(name);
    }

    private static Flyway flyway(String url, String target) {
        var config = Flyway.configure()
                .dataSource(url, ownerUser(), ownerPassword())
                .locations("classpath:db/migration");
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }

    private static UUID seedSociety(Statement s) throws Exception {
        UUID id = UUID.randomUUID();
        s.execute("INSERT INTO societies (id, name, apt_code_prefix, address_street, address_city, address_state,"
                + " address_pin, lat, lng) VALUES ('" + id + "', 'Mig Society', 'MIG', '1 St', 'City', 'ST',"
                + " '560001', 12.97, 77.59)");
        return id;
    }

    private static void seedAdmin(Statement s, UUID society, String email) throws Exception {
        s.execute("INSERT INTO admins (society_id, full_name, email, mobile, password_hash, role) VALUES ('"
                + society + "', 'Admin', '" + email + "', '9000000001', 'x', 'SUPER_ADMIN')");
    }

    private static void seedResident(Statement s, UUID society, String email) throws Exception {
        UUID flat = UUID.randomUUID();
        s.execute("INSERT INTO flats (id, society_id, flat_number) VALUES ('" + flat + "', '" + society + "', '101')");
        s.execute("INSERT INTO residents (society_id, flat_id, apt_code, full_name, email, mobile, password_hash,"
                + " ownership_type, move_in_date) VALUES ('" + society + "', '" + flat + "', 'MIG001', 'Res', '"
                + email + "', '9000000002', 'x', 'OWNER', DATE '2026-01-01')");
    }
}
