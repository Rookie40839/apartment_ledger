package com.apartmentledger.common.exception;

import lombok.Getter;

@Getter
public class BadRequestException extends RuntimeException {

    /** The society has no UPI ID or bank account yet, so nobody could pay what is being billed. */
    public static final String PAYMENT_DETAILS_MISSING = "PAYMENT_DETAILS_MISSING";

    /** The bills would be past due the moment they are made; send confirmPastDue to make them anyway. */
    public static final String BILLS_PAST_DUE = "BILLS_PAST_DUE";

    /** A machine-readable reason, so a client can open the right screen. Null for most errors. */
    private final String code;

    public BadRequestException(String message) {
        this(message, null);
    }

    public BadRequestException(String message, String code) {
        super(message);
        this.code = code;
    }
}
