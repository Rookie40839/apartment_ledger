package com.apartmentledger.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;

/**
 * The one Firebase app, shared by push notifications and SMS verification. Created only when one of
 * them is switched on; then FIREBASE_CREDENTIALS_BASE64 (the service-account JSON, base64) must be
 * valid or the application refuses to start.
 */
@Configuration
@ConditionalOnExpression("${app.push.enabled:false} or ${app.sms-verification.required:false}")
public class FirebaseConfig {

    @Bean
    public FirebaseApp firebaseApp(@Value("${app.firebase.credentials-base64:}") String credentialsBase64) {
        if (credentialsBase64 == null || credentialsBase64.isBlank()) {
            throw new IllegalStateException(
                    "Push or SMS verification is enabled but FIREBASE_CREDENTIALS_BASE64 is not set");
        }
        try {
            GoogleCredentials credentials = GoogleCredentials.fromStream(
                    new ByteArrayInputStream(Base64.getDecoder().decode(credentialsBase64.trim())));
            FirebaseOptions options = FirebaseOptions.builder().setCredentials(credentials).build();
            return FirebaseApp.getApps().isEmpty() ? FirebaseApp.initializeApp(options) : FirebaseApp.getInstance();
        } catch (IOException | IllegalArgumentException e) {
            throw new IllegalStateException(
                    "FIREBASE_CREDENTIALS_BASE64 is not a valid base64 service-account JSON", e);
        }
    }
}
