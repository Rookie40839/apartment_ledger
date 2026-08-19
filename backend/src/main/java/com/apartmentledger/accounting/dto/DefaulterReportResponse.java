package com.apartmentledger.accounting.dto;

import lombok.Data;
import java.time.LocalDate;
import java.util.UUID;

@Data
public class DefaulterReportResponse {
    private UUID flatId;
    private String flatCode; // renamed from aptCode for consistency with Excel Export
    private Long totalDuePaise;
    private Integer unpaidBillsCount;
}
