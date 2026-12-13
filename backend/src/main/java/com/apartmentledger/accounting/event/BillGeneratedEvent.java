package com.apartmentledger.accounting.event;

import java.util.UUID;

/** billType is MAINTENANCE or SPECIAL_CHARGE; description is the special charge's title. */
public record BillGeneratedEvent(
        UUID societyId,
        UUID residentId,
        String residentEmail,
        String aptCode,
        Long amountPaise,
        String billingMonth,
        UUID billId,
        String billType,
        String description
) {
}
