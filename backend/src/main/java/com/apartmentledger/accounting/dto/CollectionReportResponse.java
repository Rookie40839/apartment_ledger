package com.apartmentledger.accounting.dto;

import lombok.Data;
import java.time.LocalDate;
import java.util.UUID;

@Data
public class CollectionReportResponse {
    private UUID flatId;
    private String flatCode;
    private Long totalCollectedPaise;
    private Integer paymentsCount;
    private LocalDate lastPaymentDate;
}
