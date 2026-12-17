package com.apartmentledger.accounting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.apartmentledger.support.PostgresRedisIT;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/** V37 gives every payment a resident already submitted its own submission, and is safe on a database with none. */
class PaymentSubmissionsMigrationIT extends PostgresRedisIT {

    private static final String BEFORE = "36";

    private final UUID society = UUID.randomUUID();
    private final UUID flat = UUID.randomUUID();
    private final UUID bill = UUID.randomUUID();
    private final UUID admin = UUID.randomUUID();
    private final UUID resident = UUID.randomUUID();

    @Test
    void anEmptyDatabaseMigrates() throws Exception {
        String url = freshDatabase();
        flyway(url, BEFORE).migrate();
        flyway(url, "37").migrate();
        assertEquals(0, count(url, "SELECT count(*) FROM payment_submissions"));
    }

    @Test
    void submittedPaymentsGetASubmissionAndOthersDoNot() throws Exception {
        String url = freshDatabase();
        flyway(url, BEFORE).migrate();
        UUID waiting;
        UUID confirmed;
        UUID rejected;
        try (Connection c = connect(url); Statement s = c.createStatement()) {
            seed(s);
            waiting = submitted(s, "SUBMITTED", "AAA111111111", 100);
            confirmed = submitted(s, "CONFIRMED", "BBB111111111", 200);
            rejected = submitted(s, "FAILED", "AAA111111111", 300); // the UTR a later submission reused
            s.execute("INSERT INTO payments (society_id, bill_id, flat_id, apt_code, amount_paise, payment_method,"
                    + " payment_date, reference_id, status, recorded_by) VALUES ('" + society + "', '" + bill + "', '" + flat
                    + "', 'MIG001', 400, 'CASH', DATE '2026-01-05', 'CASH 1', 'CONFIRMED', '" + admin + "')");
        }

        flyway(url, "37").migrate();

        assertEquals(3, count(url, "SELECT count(*) FROM payment_submissions"));
        for (UUID id : new UUID[] {waiting, confirmed, rejected}) {
            assertEquals(1, count(url, "SELECT count(*) FROM payments p JOIN payment_submissions s ON s.id = p.submission_id"
                    + " WHERE p.id = '" + id + "' AND s.status = p.status AND s.total_paise = p.amount_paise"
                    + " AND s.society_id = p.society_id AND s.flat_id = p.flat_id AND s.utr_normalized = p.utr_normalized"
                    + " AND s.submitted_by = p.submitted_by AND s.submitted_at = p.submitted_at"));
        }
        assertEquals(1, count(url, "SELECT count(*) FROM payments WHERE submission_id IS NULL"));

        // The UTRs stay claimed: by the submission, not by a payments row.
        try (Connection c = connect(url); Statement s = c.createStatement()) {
            assertThrows(SQLException.class, () -> s.execute("INSERT INTO payment_submissions (society_id, flat_id, utr,"
                    + " utr_normalized, payment_method, payment_date, total_paise, submitted_by) VALUES ('" + society + "', '"
                    + flat + "', 'x', 'BBB111111111', 'UPI', DATE '2026-01-05', 1, '" + resident + "')"));
        }
    }

    /** V38: whoever recorded an old offline payment confirmed it, except where that is not known to be true. */
    @Test
    void oldOfflinePaymentsGetTheirReviewer() throws Exception {
        String url = freshDatabase();
        flyway(url, "37").migrate();
        UUID cash;
        try (Connection c = connect(url); Statement s = c.createStatement()) {
            seed(s);
            cash = offline(s, "CASH", "CONFIRMED", null);
            offline(s, "CASH", "FLAGGED", null);
            offline(s, "CASH", "CONFIRMED", "[FLAGGED as possible duplicate] [Confirmed after review]");
            offline(s, "ADVANCE", "CONFIRMED", "Applied from advance balance");
        }
        flyway(url, "38").migrate();
        assertEquals(1, count(url, "SELECT count(*) FROM payments WHERE reviewed_by IS NOT NULL OR reviewed_at IS NOT NULL"));
        assertEquals(1, count(url, "SELECT count(*) FROM payments WHERE id = '" + cash
                + "' AND reviewed_by = recorded_by AND reviewed_at = created_at"));
    }

    /** V45: an old offline payment gets its UTR, unless the same one is on another payment. */
    @Test
    void oldOfflinePaymentsGetTheirUtr_butDuplicatesAreLeftAlone() throws Exception {
        String url = freshDatabase();
        flyway(url, "44").migrate();
        UUID single;
        UUID claimed;
        try (Connection c = connect(url); Statement s = c.createStatement()) {
            seed(s);
            single = offline(s, "UPI", "CONFIRMED", null);
            reference(s, single, " abc123456789 ");
            for (int i = 0; i < 2; i++) reference(s, offline(s, "NEFT", "CONFIRMED", null), "DUP123456");
            reference(s, offline(s, "CASH", "CONFIRMED", null), "CASH123456");
            reference(s, offline(s, "UPI", "CONFIRMED", null), "gpay");
            offline(s, "CHEQUE", "CONFIRMED", null);
            claimed = offline(s, "UPI", "CONFIRMED", null);
            reference(s, claimed, "TAKEN123456");
            UUID holder = offline(s, "UPI", "CONFIRMED", null);
            reference(s, holder, "other");
            s.execute("UPDATE payments SET utr_normalized = 'TAKEN123456' WHERE id = '" + holder + "'");
        }
        flyway(url, "45").migrate();
        assertEquals(1, count(url, "SELECT count(*) FROM payments WHERE id = '" + single + "' AND utr_normalized = 'ABC123456789'"));
        assertEquals(2, count(url, "SELECT count(*) FROM payments WHERE utr_normalized IS NOT NULL"), "only that one and the holder");
        assertEquals(1, count(url, "SELECT count(*) FROM payments WHERE id = '" + claimed + "' AND utr_normalized IS NULL"));
    }

    private static void reference(Statement s, UUID payment, String reference) throws SQLException {
        s.execute("UPDATE payments SET reference_id = '" + reference + "' WHERE id = '" + payment + "'");
    }

    private UUID offline(Statement s, String method, String status, String notes) throws SQLException {
        UUID id = UUID.randomUUID();
        s.execute("INSERT INTO payments (id, society_id, bill_id, flat_id, apt_code, amount_paise, payment_method,"
                + " payment_date, status, recorded_by, notes) VALUES ('" + id + "', '" + society + "', '" + bill + "', '" + flat
                + "', 'MIG001', 100, '" + method + "', DATE '2026-01-05', '" + status + "', '" + admin + "', "
                + (notes == null ? "NULL" : "'" + notes + "'") + ")");
        return id;
    }

    private UUID submitted(Statement s, String status, String utr, int paise) throws SQLException {
        UUID id = UUID.randomUUID();
        s.execute("INSERT INTO payments (id, society_id, bill_id, flat_id, apt_code, amount_paise, payment_method, payment_date,"
                + " reference_id, utr_normalized, status, submitted_by, submitted_at) VALUES ('" + id + "', '" + society + "', '"
                + bill + "', '" + flat + "', 'MIG001', " + paise + ", 'UPI', DATE '2026-01-05', '" + utr + "', '" + utr + "', '"
                + status + "', '" + resident + "', TIMESTAMPTZ '2026-01-06 10:00:00+05:30')");
        return id;
    }

    private void seed(Statement s) throws SQLException {
        s.execute("INSERT INTO societies (id, name, apt_code_prefix, address_street, address_city, address_state,"
                + " address_pin, lat, lng) VALUES ('" + society + "', 'Mig Society', 'MIG', '1 St', 'City', 'ST',"
                + " '560001', 12.97, 77.59)");
        s.execute("INSERT INTO admins (id, society_id, full_name, email, mobile, password_hash, role) VALUES ('"
                + admin + "', '" + society + "', 'Admin', 'a@mig.test', '9000000001', 'x', 'SUPER_ADMIN')");
        s.execute("INSERT INTO flats (id, society_id, flat_number) VALUES ('" + flat + "', '" + society + "', '101')");
        s.execute("INSERT INTO bills (id, society_id, flat_id, apt_code, billing_month, base_amount_paise, total_paise,"
                + " due_date, created_by) VALUES ('" + bill + "', '" + society + "', '" + flat + "', 'MIG001',"
                + " DATE '2026-01-01', 1000, 1000, DATE '2026-01-10', '" + admin + "')");
    }

    private static int count(String url, String sql) throws SQLException {
        try (Connection c = connect(url); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static Connection connect(String url) throws SQLException {
        return DriverManager.getConnection(url, ownerUser(), ownerPassword());
    }

    private static String freshDatabase() throws SQLException {
        String name = "mig_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        try (Connection c = ownerConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE DATABASE " + name);
        }
        return jdbcUrlFor(name);
    }

    private static Flyway flyway(String url, String target) {
        var config = Flyway.configure().dataSource(url, ownerUser(), ownerPassword()).locations("classpath:db/migration");
        if (target != null) config.target(target);
        return config.load();
    }
}
