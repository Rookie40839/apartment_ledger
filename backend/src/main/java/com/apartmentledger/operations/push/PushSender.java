package com.apartmentledger.operations.push;

/** Delivers one push message to one device. Implementations must not throw for delivery problems. */
public interface PushSender {

    enum Result {
        SENT,
        /** The device token is no longer valid; it should be forgotten. */
        INVALID_TOKEN,
        /** Any other failure (network, quota, server error); the token is kept. */
        FAILED
    }

    Result send(String token, String title, String body);
}
