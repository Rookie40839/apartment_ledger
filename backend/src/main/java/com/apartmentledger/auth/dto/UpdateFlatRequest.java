package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record UpdateFlatRequest(
        String block,
        Integer floor,
        @NotBlank(message = "Status is required") String status
) {}
