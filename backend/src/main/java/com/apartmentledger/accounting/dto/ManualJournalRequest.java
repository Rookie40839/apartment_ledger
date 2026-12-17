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
    /** Refused when set: a manual journal cannot touch one flat. Older apps may still send it. */
    private UUID flatId;
}
