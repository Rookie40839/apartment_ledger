package com.apartmentledger.accounting.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.LocalDate;

/** A flat's own monthly maintenance amount, used for bills from effectiveFrom's month onwards. */
public record FlatBillingRequest(
        @NotNull(message = "customAmountPaise is required")
        @Positive(message = "customAmountPaise must be greater than zero")
        Long customAmountPaise,

        @NotNull(message = "effectiveFrom is required")
        LocalDate effectiveFrom
) {}
