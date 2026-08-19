package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.*;

public record CreateFlatRequest(
        @NotBlank String flatNumber,
        String block,
        Integer floor
) {}
