package com.apartmentledger.accounting.dto;

import java.time.ZonedDateTime;
import java.util.UUID;

/** A write-off with the names of the people involved. The reversed* fields are null while it stands. */
public record BillWriteOffDto(UUID id, UUID billId, String aptCode, long amountPaise, String reason, String writtenOffBy,
                              ZonedDateTime createdAt, String reversedBy, ZonedDateTime reversedAt, String reversalReason) {}
