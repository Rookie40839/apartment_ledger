package com.apartmentledger.accounting.dto;

/**
 * Where a resident sends the money. With a billId the caller also gets {@code payablePaise}
 * (outstanding minus payments waiting for confirmation) and {@code upiLink}, a upi://pay link for
 * that amount. The link is null when the society has no UPI ID or there is nothing left to pay.
 */
public record ResidentPaymentDetailsResponse(boolean configured, String upiVpa, String payeeName, String bankAccountName,
                                             String bankAccountNumber, String ifsc, String bankName, String upiQrUrl,
                                             Long payablePaise, String upiLink) {}
