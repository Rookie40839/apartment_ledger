package com.apartmentledger.operations.service;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static com.apartmentledger.config.rls.TestScopes.asTenant;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** W7: emails leave only once the transaction they belong to is committed. */
@SpringBootTest
@Import(ItFixtures.class)
class NotificationAfterCommitIT extends PostgresRedisIT {

    @Autowired private NotificationService notifications;
    @Autowired private TransactionTemplate tx;
    @Autowired private ItFixtures fixtures;
    @Autowired private JdbcTemplate jdbc;
    @MockBean private SesEmailService ses;

    /** Both kinds of notification in one transaction; nothing may be sent before it ends. */
    private void send(Tenant t, String to, boolean rollback) {
        asTenant(t.id(), () -> {
            tx.executeWithoutResult(status -> {
                notifications.sendNotification(t.id(), t.resident().getId(), "RESIDENT", "TEST", "Plain", "Body", "/x", to);
                notifications.sendNotification(t.id(), t.resident().getId(), "RESIDENT", "TEST", "Receipt", "Body", "/x", to,
                        "<p>x</p>", new EmailAttachment("r.pdf", "application/pdf", new byte[] {1}));
                verify(ses, never()).sendEmail(eq(to), anyString(), anyString());
                verify(ses, never()).sendEmailWithAttachment(eq(to), anyString(), anyString(), any());
                if (rollback) status.setRollbackOnly();
            });
            return null;
        });
    }

    private int rows(Tenant t) {
        return asSystem(() -> jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ?", Integer.class, t.resident().getId()));
    }

    @Test
    void aRolledBackTransactionSendsNothing() {
        Tenant t = fixtures.tenant();
        send(t, "rolledback@it.test", true);
        verify(ses, never()).sendEmail(eq("rolledback@it.test"), anyString(), anyString());
        verify(ses, never()).sendEmailWithAttachment(eq("rolledback@it.test"), anyString(), anyString(), any());
        assertEquals(0, rows(t));
    }

    @Test
    void aCommittedOneSendsBoth_andAFailingEmailHarmsNothing() {
        Tenant t = fixtures.tenant();
        doThrow(new RuntimeException("ses down")).when(ses).sendEmail(eq("sent@it.test"), anyString(), anyString());
        send(t, "sent@it.test", false);
        verify(ses).sendEmail(eq("sent@it.test"), eq("Plain"), anyString());
        verify(ses).sendEmailWithAttachment(eq("sent@it.test"), eq("Receipt"), anyString(), any());
        assertEquals(2, rows(t));
    }
}
