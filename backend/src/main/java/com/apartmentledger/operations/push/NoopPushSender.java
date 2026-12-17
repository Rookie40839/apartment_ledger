package com.apartmentledger.operations.push;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Used when push is switched off ({@code app.push.enabled=false}, the default): nothing is sent. */
@Component
@ConditionalOnProperty(name = "app.push.enabled", havingValue = "false", matchIfMissing = true)
public class NoopPushSender implements PushSender {

    @Override
    public Result send(String token, String title, String body, String link) {
        return Result.SENT;
    }
}
