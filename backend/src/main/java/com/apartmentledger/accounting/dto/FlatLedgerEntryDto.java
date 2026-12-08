package com.apartmentledger.accounting.dto;

import java.time.ZonedDateTime;
import java.util.UUID;

public record FlatLedgerEntryDto(
        UUID id,
        ZonedDateTime date,
        String description,
        String referenceType,
        UUID referenceId,
        long debitPaise,
        long creditPaise,
        long runningBalancePaise
) {}
