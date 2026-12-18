package com.apartmentledger.accounting.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * L1: what confirming (or recording) a payment would do, for the treasurer to see first. The date is the one
 * the payer typed; it decides which late fees go.
 */
public record ConfirmPreviewDto(LocalDate paymentDate, long lateFeeRemovedPaise, List<PreviewPart> parts) {

    /** One bill the payment covers. {@code outstandingPaise} is what the bill owes before any fee is removed. */
    public record PreviewPart(UUID billId, LocalDate billingMonth, long amountPaise, long outstandingPaise,
                       long lateFeeRemovedPaise) {}

    public static ConfirmPreviewDto of(LocalDate paymentDate, List<PreviewPart> parts) {
        return new ConfirmPreviewDto(paymentDate, parts.stream().mapToLong(PreviewPart::lateFeeRemovedPaise).sum(), parts);
    }
}
