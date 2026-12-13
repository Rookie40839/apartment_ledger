package com.apartmentledger.operations.service;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static com.apartmentledger.config.rls.TestScopes.asTenant;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

/** FT1: the real notification_dispatch table makes each reminder go out once, within its society only. */
@SpringBootTest
@Import(ItFixtures.class)
class NotificationDispatchIT extends PostgresRedisIT {

    @Autowired private NotificationDispatchLog dispatchLog;
    @Autowired private ItFixtures fixtures;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void aReminderIsClaimedOncePerDay() {
        Tenant t = fixtures.tenant();
        UUID bill = UUID.randomUUID();
        LocalDate day = LocalDate.of(2026, 12, 13);
        UUID resident = t.resident().getId();

        assertTrue(asTenant(t.id(), () -> dispatchLog.claim(t.id(), "BILL_DUE_3D", bill, resident, day)));
        assertFalse(asTenant(t.id(), () -> dispatchLog.claim(t.id(), "BILL_DUE_3D", bill, resident, day)), "second run skips");
        assertTrue(asTenant(t.id(), () -> dispatchLog.claim(t.id(), "BILL_OVERDUE_1D", bill, resident, day)), "another kind is separate");
        assertTrue(asTenant(t.id(), () -> dispatchLog.claim(t.id(), "BILL_DUE_3D", bill, resident, day.plusDays(1))));
        assertEquals(3, (int) asSystem(() -> jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification_dispatch WHERE reference_id = ?", Integer.class, bill)));
    }

    @Test
    void rowsAreIsolatedBySociety() {
        Tenant a = fixtures.tenant();
        Tenant b = fixtures.tenant();
        UUID ref = UUID.randomUUID();
        asTenant(b.id(), () -> dispatchLog.claim(b.id(), "ADMIN_DIGEST", ref, b.admin().getId(), LocalDate.of(2026, 12, 13)));

        assertEquals(0, (int) asTenant(a.id(), () -> jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification_dispatch WHERE reference_id = ?", Integer.class, ref)));
        assertThrows(DataAccessException.class, () -> asTenant(a.id(),
                () -> dispatchLog.claim(b.id(), "ADMIN_DIGEST", UUID.randomUUID(), b.admin().getId(), LocalDate.of(2026, 12, 13))),
                "WITH CHECK refuses a row for another society");
    }
}
