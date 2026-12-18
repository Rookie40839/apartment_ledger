package com.apartmentledger.accounting.dto;

import lombok.Data;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Data
public class CollectionReportResponse {
    private UUID flatId;
    private String flatCode;
    private Long totalCollectedPaise; // money received: CONFIRMED payments, not paid from credit, plus keptAsCreditPaise
    private long keptAsCreditPaise;   // L2: money received that went to the flat's credit (UTR extra, online excess)
    private long paidFromCreditPaise; // credit spent on bills; it was counted above when it came in
    private Long flaggedPaise;        // FLAGGED payments awaiting review, not counted above
    private Integer paymentsCount;
    private LocalDate lastPaymentDate;
    /** Everyone who entered, and who confirmed, the payments in this row: "Asha Rao (ACCOUNTANT)". */
    private List<String> enteredBy;
    private List<String> confirmedBy;
}
