package com.apartmentledger.accounting.dto;

import lombok.Data;
import java.util.Map;
import java.util.UUID;

@Data
public class TrialBalanceResponse {
    private UUID societyId;
    private Map<String, Long> accountBalancesPaise;
    private Long totalDebits;
    private Long totalCredits;
}
