package com.apartmentledger.accounting.dto;

import java.time.ZonedDateTime;

/** Who did one step of a payment, and when. {@code role} is null when the system did it. */
public record PaymentActor(String name, String role, ZonedDateTime at) {

    /** For reports: "Asha Rao (ACCOUNTANT)". */
    public String label() {
        return role == null ? name : name + " (" + role.replace('_', ' ') + ")";
    }
}
