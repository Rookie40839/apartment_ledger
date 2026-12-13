package com.apartmentledger.accounting.dto;

import java.time.LocalDate;
import java.util.UUID;

public record FlatBillingResponse(UUID flatId, long customAmountPaise, LocalDate effectiveFrom) {}
