package com.apartmentledger.operations.email;

import com.apartmentledger.operations.service.EmailAttachment;
import java.util.List;

/**
 * One email. {@code text} is a plain version for mail apps that do not show HTML (OTP mail at least);
 * {@code type} is a short tag for the provider's reports, such as "otp" or "receipt".
 */
public record EmailMessage(String to, String subject, String html, String text, List<EmailAttachment> attachments,
                           EmailCategory category, String type) {

    public EmailMessage {
        attachments = attachments == null ? List.of() : List.copyOf(attachments);
    }

    public static EmailMessage of(EmailCategory category, String type, String to, String subject, String html) {
        return new EmailMessage(to, subject, html, null, List.of(), category, type);
    }

    public EmailMessage withText(String plain) {
        return new EmailMessage(to, subject, html, plain, attachments, category, type);
    }

    public EmailMessage withAttachment(EmailAttachment attachment) {
        return attachment == null ? this : new EmailMessage(to, subject, html, text, List.of(attachment), category, type);
    }
}
