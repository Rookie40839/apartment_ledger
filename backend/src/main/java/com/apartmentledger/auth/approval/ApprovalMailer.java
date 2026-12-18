package com.apartmentledger.auth.approval;

import com.apartmentledger.operations.email.EmailCategory;
import com.apartmentledger.operations.email.EmailMessage;
import com.apartmentledger.operations.email.EmailSender;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.util.HtmlUtils;

/**
 * FT5 emails: to approvers when a registration waits, to the person when it is decided. Sent only
 * after the transaction commits, so a rolled-back registration never sends mail, and a mail failure
 * never undoes the registration or the decision.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApprovalMailer {

    private final EmailSender emailSender;

    /** A new registration is waiting: tell every approver. */
    public void requestToApprovers(List<String> approverEmails, String what, String who, String reason) {
        String html = page("A registration is waiting for approval",
                "<p>" + esc(who) + " registered " + esc(what) + ", but the location check did not pass ("
                        + esc(reasonText(reason)) + ").</p>"
                        + "<p>Open <b>Approvals</b> in ApartmentLedger to approve or reject it.</p>");
        for (String to : approverEmails) {
            send(to, "Approval needed: " + what, html);
        }
    }

    /** W6: every staff account waits; locationReason is null when the location check passed. */
    public void staffRequestToApprovers(List<String> approverEmails, String what, String who, String locationReason) {
        String html = page("A staff registration is waiting for approval",
                "<p>" + esc(who) + " registered " + esc(what) + ". Every staff account needs an approval.</p>"
                        + (locationReason == null ? "" : "<p>The location check did not pass ("
                                + esc(reasonText(locationReason)) + ").</p>")
                        + "<p>Open <b>Approvals</b> in ApartmentLedger to approve or reject it.</p>");
        for (String to : approverEmails) {
            send(to, "Approval needed: " + what, html);
        }
    }

    public void approved(String to, String what) {
        send(to, "Your registration was approved", page("You're approved",
                "<p>Your registration for " + esc(what) + " was approved. You can sign in now.</p>"));
    }

    public void rejected(String to, String what, String reason) {
        send(to, "Your registration was not approved", page("Registration not approved",
                "<p>Your registration for " + esc(what) + " was not approved.</p>"
                        + "<p>Reason: " + esc(reason) + "</p>"
                        + "<p>If you think this is a mistake, contact your society committee.</p>"));
    }

    static String reasonText(String reason) {
        if (reason == null) {
            return "unknown";
        }
        return switch (reason) {
            case "MISSING" -> "no location was shared";
            case "INACCURATE" -> "the location was not accurate enough";
            case "OUTSIDE_RADIUS" -> "the location is too far from the society";
            case "NO_SOCIETY_LOCATION" -> "the society has no location to compare with";
            default -> reason;
        };
    }

    private static String esc(String text) {
        return text == null ? "" : HtmlUtils.htmlEscape(text);
    }

    private static String page(String heading, String body) {
        return "<html><body style=\"font-family:Arial,sans-serif;color:#1f2937\"><h2>" + esc(heading) + "</h2>"
                + body + "<p style=\"color:#6b7280;font-size:12px\">ApartmentLedger</p></body></html>";
    }

    private void send(String to, String subject, String html) {
        if (to == null || to.isBlank()) {
            return;
        }
        Runnable task = () -> {
            try {
                emailSender.send(EmailMessage.of(EmailCategory.CRITICAL, "approval", to, subject, html));
            } catch (RuntimeException e) {
                log.error("Approval email failed: {}", subject, e);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }
}
