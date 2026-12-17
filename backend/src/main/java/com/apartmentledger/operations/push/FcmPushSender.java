package com.apartmentledger.operations.push;

import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.Notification;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;


/**
 * Sends through Firebase Cloud Messaging. Active only with {@code app.push.enabled=true}; the
 * Firebase app itself comes from {@link com.apartmentledger.config.FirebaseConfig}.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.push.enabled", havingValue = "true")
public class FcmPushSender implements PushSender {

    private final FirebaseMessaging messaging;

    public FcmPushSender(FirebaseApp firebaseApp) {
        this.messaging = FirebaseMessaging.getInstance(firebaseApp);
    }

    /** What the phone reads when the push is tapped, to open the same screen as the in-app notification. */
    static Map<String, String> data(String link) {
        return link == null || link.isBlank() ? Map.of() : Map.of("link", link);
    }

    @Override
    public Result send(String token, String title, String body, String link) {
        Message message = Message.builder()
                .setToken(token)
                .setNotification(Notification.builder().setTitle(title).setBody(body).build())
                .putAllData(data(link))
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
