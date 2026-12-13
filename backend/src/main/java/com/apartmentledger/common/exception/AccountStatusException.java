package com.apartmentledger.common.exception;

/**
 * FT5: a 403 for an account that cannot sign in yet (or ever), with a code the apps use to show
 * the right screen: ACCOUNT_PENDING_APPROVAL or ACCOUNT_REJECTED.
 */
public class AccountStatusException extends ForbiddenException {

    public static final String PENDING = "ACCOUNT_PENDING_APPROVAL";
    public static final String REJECTED = "ACCOUNT_REJECTED";

    private final String code;

    public AccountStatusException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    /** Throws for PENDING_APPROVAL and REJECTED, and the plain "inactive" 403 for any other non-ACTIVE status. */
    public static void requireActive(String status) {
        if ("ACTIVE".equals(status)) {
            return;
        }
        if ("PENDING_APPROVAL".equals(status)) {
            throw new AccountStatusException(PENDING, "Your registration is waiting for approval");
        }
        if ("REJECTED".equals(status)) {
            throw new AccountStatusException(REJECTED, "Your registration was not approved");
        }
        throw new ForbiddenException("Account is inactive");
    }
}
