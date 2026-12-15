package com.apartmentledger.accounting.dto;

/** PUT /admin/settings/payment-details. Replaces every field; blank clears one. */
public record PaymentDetailsRequest(String upiVpa, String payeeName, String bankAccountName, String bankAccountNumber,
                                    String ifsc, String bankName, String upiQrS3Key) {}
