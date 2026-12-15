package com.apartmentledger.accounting.dto;

import java.time.LocalDate;
import java.util.UUID;

/** A resident says they paid the society directly. {@code utr} is the bank reference. */
public record SubmitPaymentRequest(UUID billId, Long amountPaise, String paymentMethod, String utr,
                                   LocalDate paymentDate, String note) {}
