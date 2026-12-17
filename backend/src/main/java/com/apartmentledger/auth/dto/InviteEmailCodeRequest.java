package com.apartmentledger.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** The code that was emailed to the invited address. */
public record InviteEmailCodeRequest(@NotBlank String otp) {}
