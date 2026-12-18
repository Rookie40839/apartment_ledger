package com.apartmentledger.operations.email;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** L3: production refuses to start without real email, and says which variable is missing. */
class EmailStartupCheckTest {

    private static EmailStartupCheck check(String provider, String key, String from) {
        EmailStartupCheck c = new EmailStartupCheck();
        c.provider = provider;
        c.apiKey = key;
        c.fromAddress = from;
        return c;
    }

    @Test
    void failsWithoutTheKeyAndNamesIt() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> check("brevo", "", "no-reply@society.test").validate());
        assertTrue(e.getMessage().contains("BREVO_API_KEY"), e.getMessage());
        assertFalse(e.getMessage().contains("EMAIL_FROM_ADDRESS"));
    }

    @Test
    void failsOnTheLogProviderOrWithoutASender() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> check("log", "secret-value-123", " ").validate());
        assertTrue(e.getMessage().contains("EMAIL_PROVIDER must be brevo"), e.getMessage());
        assertTrue(e.getMessage().contains("EMAIL_FROM_ADDRESS"), e.getMessage());
        assertFalse(e.getMessage().contains("secret-value-123"), "never the value");
    }

    @Test
    void passesWhenEverythingIsSet() {
        assertDoesNotThrow(() -> check("brevo", "k", "no-reply@society.test").validate());
    }
}
