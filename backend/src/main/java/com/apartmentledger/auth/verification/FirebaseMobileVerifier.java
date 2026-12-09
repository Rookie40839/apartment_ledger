package com.apartmentledger.auth.verification;

import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseToken;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/**
 * Accepts the ID token Firebase issues after the phone received and entered an SMS code. The
 * token must be genuine (signature, audience, expiry checked by the Admin SDK), have been created by
 * phone sign-in, and be recent so an old token cannot be replayed.
 */
@Component
@ConditionalOnProperty(name = "app.sms-verification.required", havingValue = "true")
public class FirebaseMobileVerifier implements MobileVerifier {

    static final long MAX_AGE_SECONDS = 600;

    private final FirebaseAuth firebaseAuth;

    public FirebaseMobileVerifier(FirebaseApp firebaseApp) {
        this.firebaseAuth = FirebaseAuth.getInstance(firebaseApp);
    }

    @Override
    public Optional<String> verifiedPhone(String idToken) {
        if (idToken == null || idToken.isBlank()) {
            return Optional.empty();
        }
        try {
            FirebaseToken token = firebaseAuth.verifyIdToken(idToken.trim());
            return acceptedPhone(token.getClaims(), Instant.now().getEpochSecond());
        } catch (FirebaseAuthException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** The claim checks, separated from the signature check so they can be tested without Firebase. */
    static Optional<String> acceptedPhone(Map<String, Object> claims, long nowEpochSeconds) {
        Object phone = claims.get("phone_number");
        Object authTime = claims.get("auth_time");
        Object firebase = claims.get("firebase");
        if (!(phone instanceof String number) || number.isBlank() || !(authTime instanceof Number signedInAt)) {
            return Optional.empty();
        }
        if (!(firebase instanceof Map<?, ?> info) || !"phone".equals(info.get("sign_in_provider"))) {
            return Optional.empty();
        }
        if (nowEpochSeconds - signedInAt.longValue() > MAX_AGE_SECONDS) {
            return Optional.empty();
        }
        return Optional.of(number);
    }
}
