package com.apartmentledger.accounting.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.util.UUID;

@Data
public class AdvanceRefundRequest {
    @NotNull
    private UUID flatId;

    @NotNull
    @Positive
    private Long amountPaise;

    private String note;
}
