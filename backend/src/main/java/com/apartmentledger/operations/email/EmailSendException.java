package com.apartmentledger.operations.email;

/** A send that failed. Carries the HTTP status and the provider's error code, never the API key or the request. */
public class EmailSendException extends RuntimeException {

    private final int status;
    private final String code;

    public EmailSendException(int status, String code, Throwable cause) {
        super("Email not sent" + (status > 0 ? " (HTTP " + status + (code == null ? "" : ", " + code) + ")" : ""), cause);
        this.status = status;
        this.code = code;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }
}
