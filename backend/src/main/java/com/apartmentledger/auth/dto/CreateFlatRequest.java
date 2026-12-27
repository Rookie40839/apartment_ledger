package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.*;

public record CreateFlatRequest(
        @NotBlank @Size(max = 20) String flatNumber,
        @Size(max = 10) String block,
        Integer floor
) {}
