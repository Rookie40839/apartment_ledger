package com.apartmentledger.accounting.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import java.math.BigDecimal;
import java.util.UUID;

@Data
public class RazorpayOrderRequest {
    @NotNull(message = "Bill ID is required")
    private UUID billId;
    
    @NotNull(message = "Amount is required")
    private BigDecimal amount; // in paise
}
