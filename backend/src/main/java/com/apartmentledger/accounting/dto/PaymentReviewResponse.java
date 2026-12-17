package com.apartmentledger.accounting.dto;

import java.util.UUID;

/** The outcome of a confirm or reject: the id that was sent, and CONFIRMED or FAILED. */
public record PaymentReviewResponse(UUID id, String status) {}
