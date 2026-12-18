package com.apartmentledger.operations.email;

import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** L3: production must send real email. Names what is missing, never its value. */
@Component
@Profile("prod")
public class EmailStartupCheck {

    @Value("${app.email.provider:log}")
    String provider;

    @Value("${app.email.brevo.api-key:}")
    String apiKey;

    @Value("${app.email.from-address:}")
    String fromAddress;

    @PostConstruct
    public void validate() {
        List<String> missing = new ArrayList<>();
        if (!"brevo".equalsIgnoreCase(provider == null ? "" : provider.trim())) missing.add("EMAIL_PROVIDER must be brevo");
        if (apiKey == null || apiKey.isBlank()) missing.add("BREVO_API_KEY");
        if (fromAddress == null || fromAddress.isBlank()) missing.add("EMAIL_FROM_ADDRESS");
        if (!missing.isEmpty()) {
            throw new IllegalStateException("FATAL: Production startup aborted. Email is not set up: " + String.join(", ", missing));
        }
    }
}
