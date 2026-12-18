package com.apartmentledger.support;

import static org.mockito.ArgumentMatchers.argThat;

import com.apartmentledger.operations.email.EmailMessage;

/** L3: Mockito matchers for {@link EmailMessage}. A null part matches anything. */
public final class Mail {

    private Mail() {
    }

    /** To exactly {@code to}; subject and HTML containing the given text. */
    public static EmailMessage mail(String to, String subject, String html) {
        return argThat(m -> m != null && (to == null || to.equals(m.to()))
                && (subject == null || (m.subject() != null && m.subject().contains(subject)))
                && (html == null || (m.html() != null && m.html().contains(html))));
    }

    /** The same, and it carries an attachment. */
    public static EmailMessage attached(String to, String subject) {
        return argThat(m -> m != null && !m.attachments().isEmpty() && (to == null || to.equals(m.to()))
                && (subject == null || (m.subject() != null && m.subject().contains(subject))));
    }
}
