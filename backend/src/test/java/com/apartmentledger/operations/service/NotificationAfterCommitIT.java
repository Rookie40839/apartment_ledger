package com.apartmentledger.operations.service;

import com.apartmentledger.operations.email.EmailSender;
import com.apartmentledger.support.Mail;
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
    @MockBean private EmailSender emailSender;

    /** Both kinds of notification in one transaction; nothing may be sent before it ends. */
    private void send(Tenant t, String to, boolean rollback) {
        asTenant(t.id(), () -> {
            tx.executeWithoutResult(status -> {
                notifications.sendNotification(t.id(), t.resident().getId(), "RESIDENT", "TEST", "Plain", "Body", "/x", to);
                notifications.sendNotification(t.id(), t.resident().getId(), "RESIDENT", "TEST", "Receipt", "Body", "/x", to,
                        "<p>x</p>", new EmailAttachment("r.pdf", "application/pdf", new byte[] {1}));
                verify(emailSender, never()).send(Mail.mail(to, null, null));
                verify(emailSender, never()).send(Mail.attached(to, null));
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
        verify(emailSender, never()).send(Mail.mail("rolledback@it.test", null, null));
        verify(emailSender, never()).send(Mail.attached("rolledback@it.test", null));
        assertEquals(0, rows(t));
    }

    @Test
    void aCommittedOneSendsBoth_andAFailingEmailHarmsNothing() {
        Tenant t = fixtures.tenant();
        doThrow(new RuntimeException("emailSender down")).when(emailSender).send(Mail.mail("sent@it.test", null, null));
        send(t, "sent@it.test", false);
        verify(emailSender).send(Mail.mail("sent@it.test", "Plain", null));
        verify(emailSender).send(Mail.attached("sent@it.test", "Receipt"));
        assertEquals(2, rows(t));
    }
}
