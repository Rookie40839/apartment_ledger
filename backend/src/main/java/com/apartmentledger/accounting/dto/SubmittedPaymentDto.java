package com.apartmentledger.accounting.dto;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

/**
 * One transfer a resident submitted: a row of the committee's "to confirm" list. {@code id} is the
 * submission's, {@code amountPaise} the whole transfer, and {@code billId} the first bill, which app
 * builds from before split payments need.
 */
public record SubmittedPaymentDto(UUID id, String status, UUID billId, UUID flatId, String aptCode, String residentName,
                                  Long amountPaise, String paymentMethod, String utr, LocalDate paymentDate,
                                  ZonedDateTime submittedAt, String notes, List<BillShare> allocations) {

    /** The part of the transfer that pays one bill. */
    public record BillShare(UUID paymentId, UUID billId, String aptCode, LocalDate billingMonth, String billType,
                            Long amountPaise) {}
}
