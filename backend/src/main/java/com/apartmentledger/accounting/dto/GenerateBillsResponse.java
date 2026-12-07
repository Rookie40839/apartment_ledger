package com.apartmentledger.accounting.dto;

import com.apartmentledger.accounting.entity.Bill;
import java.util.List;

public record GenerateBillsResponse(
        int created,
        int skippedExisting,
        List<Bill> bills
) {}
