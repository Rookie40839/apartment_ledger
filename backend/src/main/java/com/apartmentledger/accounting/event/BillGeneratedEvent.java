package com.apartmentledger.accounting.event;

import java.util.UUID;

public record BillGeneratedEvent(
        UUID societyId,
        UUID residentId,
        String residentEmail,
        String aptCode,
        Long amountPaise,
        String billingMonth,
        UUID billId
) {
}
