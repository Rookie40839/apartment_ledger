package com.apartmentledger.accounting.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/** MB-004: a one-off charge to one flat (repairs, a fine, a share of a common cost). */
public record SpecialChargeRequest(
        @NotNull UUID flatId,
        @NotBlank @Size(max = 200) String title,
        @NotNull @Positive Long amountPaise,
        @NotNull LocalDate dueDate) {
}
