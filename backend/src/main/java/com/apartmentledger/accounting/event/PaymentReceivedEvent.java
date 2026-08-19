package com.apartmentledger.accounting.event;

import java.util.UUID;

public record PaymentReceivedEvent(
        UUID societyId,
        UUID residentId,
        String residentEmail,
        String aptCode,
        Long amountPaise,
        String referenceNumber,
        UUID paymentId
) {
}
