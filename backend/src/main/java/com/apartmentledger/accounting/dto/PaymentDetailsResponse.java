package com.apartmentledger.accounting.dto;

import java.time.ZonedDateTime;

/**
 * The society's payment details as admins see them. {@code configured} is true once residents can
 * pay: a UPI ID or a bank account is set. {@code upiQrUrl} is a short-lived signed link.
 */
public record PaymentDetailsResponse(boolean configured, String upiVpa, String payeeName, String bankAccountName,
                                     String bankAccountNumber, String ifsc, String bankName, String upiQrS3Key,
                                     String upiQrUrl, ZonedDateTime updatedAt) {}
