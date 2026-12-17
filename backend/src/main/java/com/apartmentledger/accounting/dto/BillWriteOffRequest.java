package com.apartmentledger.accounting.dto;

/** amountPaise is needed for a write-off and ignored for its reversal, which undoes all of it. */
public record BillWriteOffRequest(Long amountPaise, String reason) {}
