package com.apartmentledger.accounting.dto;

import com.apartmentledger.accounting.entity.Bill;
import java.util.List;
import java.util.UUID;

/** {@code bills} holds only the bills made now; {@code skipped} the flats that already had one for the month. */
public record GenerateBillsResponse(
        int created,
        int skippedExisting,
        List<Bill> bills,
        List<SkippedFlat> skipped
) {
    public record SkippedFlat(UUID flatId, String flat, UUID billId) {}
}
