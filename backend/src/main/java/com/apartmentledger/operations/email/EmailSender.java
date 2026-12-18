package com.apartmentledger.operations.email;

/**
 * L3: the one way the app sends email. The provider (Brevo, or the log in development) sits behind it, and so
 * does the daily budget ({@link BudgetedEmailSender}). A failure throws {@link EmailSendException}.
 */
public interface EmailSender {
    void send(EmailMessage message);
}
