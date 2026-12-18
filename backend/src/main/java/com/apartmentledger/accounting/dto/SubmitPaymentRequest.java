package com.apartmentledger.accounting.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A resident says they paid the society directly. {@code utr} is the bank reference of one transfer,
 * and {@code allocations} say how much of it goes to which bill.
 *
 * <p>App builds from before split payments send {@code billId} and {@code amountPaise} instead; they
 * are read as one allocation, and ignored when allocations are given.
 *
 * <p>L2: {@code extraPaise} is money sent beyond the bills, kept as credit for the flat once confirmed.
 * Builds from before L2 do not send it: 0.
 */
public record SubmitPaymentRequest(UUID billId, Long amountPaise, String paymentMethod, String utr,
                                   LocalDate paymentDate, String note, List<Allocation> allocations, Long extraPaise) {

    public SubmitPaymentRequest(UUID billId, Long amountPaise, String paymentMethod, String utr,
                                LocalDate paymentDate, String note, List<Allocation> allocations) {
        this(billId, amountPaise, paymentMethod, utr, paymentDate, note, allocations, null);
    }

    public long extra() {
        return extraPaise == null ? 0L : extraPaise;
    }

    public record Allocation(UUID billId, Long amountPaise) {}

    public List<Allocation> effectiveAllocations() {
        return allocations != null ? allocations : List.of(new Allocation(billId, amountPaise));
    }
}
