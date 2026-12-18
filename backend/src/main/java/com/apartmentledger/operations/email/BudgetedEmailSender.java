package com.apartmentledger.operations.email;

/** The {@link EmailSender} the app uses: the daily budget, then the provider. */
public class BudgetedEmailSender implements EmailSender {

    private final EmailBudget budget;
    private final EmailSender provider;

    public BudgetedEmailSender(EmailBudget budget, EmailSender provider) {
        this.budget = budget;
        this.provider = provider;
    }

    @Override
    public void send(EmailMessage message) {
        if (budget.take(message.category())) {
            provider.send(message);
        }
    }
}
