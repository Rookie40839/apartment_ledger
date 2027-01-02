package com.apartmentledger.accounting.dto;

import java.util.UUID;

/** A flat to pick in an accounting form: its label ("B-101") and, when someone lives there, the apartment code. */
public record FlatOptionDto(UUID flatId, String label, String block, String aptCode) {
}
