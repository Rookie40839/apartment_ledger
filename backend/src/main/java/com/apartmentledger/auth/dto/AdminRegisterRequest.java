package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.*;

public record AdminRegisterRequest(
        @NotBlank String token,
        @NotBlank String fullName,
        @NotBlank @Email String email,
        @NotBlank String mobile,
        @NotBlank @Size(min = 8) String password
) {}
