package com.apartmentledger.accounting.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import java.math.BigDecimal;
import java.util.UUID;

@Data
public class RazorpayOrderRequest {
    @NotNull(message = "Bill ID is required")
    private UUID billId;

    // Ignored by server; amount is always derived from the bill.
    private BigDecimal amount;
}
