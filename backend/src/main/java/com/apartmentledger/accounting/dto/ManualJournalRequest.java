package com.apartmentledger.accounting.dto;

import lombok.Data;
import java.util.UUID;

@Data
public class ManualJournalRequest {
    private UUID societyId;
    private String debitAccountType;
    private String creditAccountType;
    private Long amountPaise;
    private String description;
    /** Required when either side is ACCOUNTS_RECEIVABLE or RESIDENT_ADVANCE; must be a flat of the caller's society. */
    private UUID flatId;
}
