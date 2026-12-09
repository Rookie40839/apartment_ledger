package com.apartmentledger.operations.push;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.Notification;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;

/**
 * Sends through Firebase Cloud Messaging. Active only with {@code app.push.enabled=true}; then the
 * service-account JSON must be supplied base64-encoded in {@code app.push.firebase-credentials-base64}
 * (env FIREBASE_CREDENTIALS_BASE64) or the application refuses to start.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.push.enabled", havingValue = "true")
public class FcmPushSender implements PushSender {

    private final FirebaseMessaging messaging;

    public FcmPushSender(@Value("${app.push.firebase-credentials-base64:}") String credentialsBase64) {
        if (credentialsBase64 == null || credentialsBase64.isBlank()) {
            throw new IllegalStateException("app.push.enabled is true but FIREBASE_CREDENTIALS_BASE64 is not set");
        }
        try {
            GoogleCredentials credentials = GoogleCredentials.fromStream(
                    new ByteArrayInputStream(Base64.getDecoder().decode(credentialsBase64.trim())));
            FirebaseOptions options = FirebaseOptions.builder().setCredentials(credentials).build();
            FirebaseApp app = FirebaseApp.getApps().isEmpty()
                    ? FirebaseApp.initializeApp(options)
                    : FirebaseApp.getInstance();
            this.messaging = FirebaseMessaging.getInstance(app);
        } catch (IOException | IllegalArgumentException e) {
            throw new IllegalStateException("FIREBASE_CREDENTIALS_BASE64 is not a valid base64 service-account JSON", e);
        }
    }

    @Override
    public Result send(String token, String title, String body) {
        Message message = Message.builder()
                .setToken(token)
                .setNotification(Notification.builder().setTitle(title).setBody(body).build())
                .build();
        try {
            messaging.send(message);
            return Result.SENT;
        } catch (FirebaseMessagingException e) {
            MessagingErrorCode code = e.getMessagingErrorCode();
            if (code == MessagingErrorCode.UNREGISTERED || code == MessagingErrorCode.INVALID_ARGUMENT) {
                return Result.INVALID_TOKEN;
            }
            log.warn("Push send failed ({})", code);
            return Result.FAILED;
        } catch (RuntimeException e) {
            log.warn("Push send failed: {}", e.toString());
            return Result.FAILED;
        }
    }
}
