package com.apartmentledger.accounting.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * L1: what confirming (or recording) a payment would do, for the treasurer to see first. The date is the one
 * the payer typed; it decides which late fees go.
 *
 * <p>L2: {@code creditPaise} is what becomes credit for the flat: parts larger than their bill owes, parts for
 * a bill that was paid or voided meanwhile, and the submission's extra. {@code creditPaysMonths} are the months
 * of the flat's open bills that credit will then pay, oldest first.
 *
 * <p>{@code lateFeeAddedPaise}: late fees held back while the payment waited that confirming adds, because it was
 * made on or after the night they were due. They stay owed.
 */
public record ConfirmPreviewDto(LocalDate paymentDate, long lateFeeRemovedPaise, List<PreviewPart> parts,
                                long extraPaise, long creditPaise, List<LocalDate> creditPaysMonths,
                                long lateFeeAddedPaise) {

    /**
     * One bill the payment covers. {@code outstandingPaise} is what the bill owes before any fee is removed;
     * {@code appliedPaise} goes to the bill and {@code toCreditPaise} to the flat's credit.
     */
    public record PreviewPart(UUID billId, LocalDate billingMonth, long amountPaise, long outstandingPaise,
                              long lateFeeRemovedPaise, long appliedPaise, long toCreditPaise,
                              long lateFeeAddedPaise) {}

    public static ConfirmPreviewDto of(LocalDate paymentDate, List<PreviewPart> parts) {
        return of(paymentDate, parts, 0L, List.of());
    }

    public static ConfirmPreviewDto of(LocalDate paymentDate, List<PreviewPart> parts, long extraPaise,
                                       List<LocalDate> creditPaysMonths) {
        long credit = extraPaise + parts.stream().mapToLong(PreviewPart::toCreditPaise).sum();
        return new ConfirmPreviewDto(paymentDate, parts.stream().mapToLong(PreviewPart::lateFeeRemovedPaise).sum(),
                parts, extraPaise, credit, creditPaysMonths,
                parts.stream().mapToLong(PreviewPart::lateFeeAddedPaise).sum());
    }
}
