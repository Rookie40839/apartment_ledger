package com.apartmentledger.auth.verification;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** Used while SMS verification is off; it is never consulted then, and proves nothing if it were. */
@Component
@ConditionalOnProperty(name = "app.sms-verification.required", havingValue = "false", matchIfMissing = true)
public class NoopMobileVerifier implements MobileVerifier {

    @Override
    public Optional<String> verifiedPhone(String proof) {
        return Optional.empty();
    }
}
