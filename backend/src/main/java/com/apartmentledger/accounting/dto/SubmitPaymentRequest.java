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
 */
public record SubmitPaymentRequest(UUID billId, Long amountPaise, String paymentMethod, String utr,
                                   LocalDate paymentDate, String note, List<Allocation> allocations) {

    public record Allocation(UUID billId, Long amountPaise) {}

    public List<Allocation> effectiveAllocations() {
        return allocations != null ? allocations : List.of(new Allocation(billId, amountPaise));
    }
}
