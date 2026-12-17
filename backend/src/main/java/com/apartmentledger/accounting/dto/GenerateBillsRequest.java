package com.apartmentledger.accounting.dto;

import lombok.Data;
import java.time.LocalDate;
import java.util.UUID;

@Data
public class GenerateBillsRequest {
    private UUID societyId;
    private LocalDate billingMonth;
    private String description;
    /** Needed when the bills would already be past their due date. */
    private boolean confirmPastDue;
}
