package com.apartmentledger.auth.dto;

public record InviteInfoResponse(
        String societyName,
        String flatNumber,
        String role,
        String maskedEmail   // a***@gmail.com: the only address that can register with this invite
) {}
