package com.apartmentledger.operations.service;

import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Remembers which reminders went out (notification_dispatch), so each is sent once only even
 * if a job runs twice or two instances race. Claim inside the sending transaction, then send:
 * if the send rolls back, so does the claim.
 */
@Component
@RequiredArgsConstructor
public class NotificationDispatchLog {

    private final JdbcTemplate jdbc;

    /** True if this reminder had not gone out yet and is now recorded; false means skip it. */
    public boolean claim(UUID societyId, String kind, UUID referenceId, UUID recipientId, LocalDate sentOn) {
        return jdbc.update("INSERT INTO notification_dispatch (society_id, kind, reference_id, recipient_id, sent_on) "
                        + "VALUES (?, ?, ?, ?, ?) ON CONFLICT DO NOTHING",
                societyId, kind, referenceId, recipientId, sentOn) == 1;
    }
}
