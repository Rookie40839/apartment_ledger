package com.apartmentledger.accounting.dto;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.UUID;

/** One row of the committee's "to confirm" list. */
public record SubmittedPaymentDto(UUID id, UUID billId, UUID flatId, String aptCode, String residentName,
                                  LocalDate billingMonth, String billType, Long amountPaise, String paymentMethod,
                                  String utr, LocalDate paymentDate, ZonedDateTime submittedAt, String notes) {}
