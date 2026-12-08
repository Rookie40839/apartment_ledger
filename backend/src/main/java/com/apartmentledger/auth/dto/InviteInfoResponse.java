package com.apartmentledger.auth.dto;

public record InviteInfoResponse(
        String societyName,
        String flatNumber,
        String role
) {}
