package com.apartmentledger.accounting.dto;

import java.util.UUID;

/** A flat's credit with the society (RESIDENT_ADVANCE credit balance), in paise. */
public record AdvanceBalanceDto(
        UUID flatId,
        String aptCode,
        long balancePaise
) {}
