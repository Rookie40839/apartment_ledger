package com.apartmentledger.accounting.dto;

import lombok.Data;
import java.time.LocalDate;
import java.util.UUID;

@Data
public class CollectionReportResponse {
    private UUID flatId;
    private String flatCode;
    private Long totalCollectedPaise; // CONFIRMED payments only
    private Long flaggedPaise;        // FLAGGED payments awaiting review, not counted above
    private Integer paymentsCount;
    private LocalDate lastPaymentDate;
}
