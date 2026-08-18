package com.apartmentledger.auth.dto;

public record OtpVerifyResponse(boolean verified, String verificationToken) {}
