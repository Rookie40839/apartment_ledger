package com.apartmentledger.accounting.dto;

import java.util.Map;

public record BalanceSheetResponse(
        long totalAssetsPaise,
        long totalLiabilitiesAndEquityPaise,
        boolean balanced,
        Map<String, Long> assetsPaise,
        Map<String, Long> liabilitiesAndEquityPaise,
        long totalLiabilitiesPaise,
        Map<String, Long> liabilitiesPaise
) {}
