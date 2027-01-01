package com.apartmentledger.sales;

import com.apartmentledger.operations.email.EmailCategory;
import com.apartmentledger.operations.email.EmailMessage;
import com.apartmentledger.operations.email.EmailSender;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * Tells the platform team about a saved demo request. The request is already in the database, so a
 * failure here is only logged. NORMAL, not CRITICAL: anyone can submit the form, and it must never
 * use up the emails kept for sign-in codes.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DemoRequestMailer {

    private final EmailSender emailSender;

    @Value("${app.platform-admin-emails:}")
    private String platformAdminEmails;

    public void notifyTeam(DemoRequest r) {
        String html = "<html><body style=\"font-family:Arial,sans-serif;color:#1f2937\"><h2>New demo request</h2>"
                + "<p><b>" + esc(r.getName()) + "</b><br>" + esc(r.getMobile()) + "</p>"
                + "<p>" + esc(r.getSocietyName()) + ", " + esc(r.getCity()) + "<br>" + r.getFlatCount() + " flats</p>"
                + "</body></html>";
        Arrays.stream(platformAdminEmails.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(to -> {
            try {
                emailSender.send(EmailMessage.of(EmailCategory.NORMAL, "demo-request", to,
                        "Demo request: " + r.getSocietyName().replaceAll("\\s+", " "), html));
            } catch (RuntimeException e) {
                log.error("Demo request {} is saved, but the email about it failed", r.getId(), e);
            }
        });
    }

    private static String esc(String text) {
        return HtmlUtils.htmlEscape(text);
    }
}
