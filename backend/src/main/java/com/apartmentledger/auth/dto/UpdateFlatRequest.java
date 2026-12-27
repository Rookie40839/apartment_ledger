package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateFlatRequest(
        @Size(max = 10) String block,
        Integer floor,
        @NotBlank(message = "Status is required") @Size(max = 20) String status
) {}
