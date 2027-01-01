package com.apartmentledger.accounting.dto;

import java.util.UUID;

/** A flat that has bills, with the apartment code written on them. */
public record BilledFlatDto(UUID flatId, String aptCode) {
}
