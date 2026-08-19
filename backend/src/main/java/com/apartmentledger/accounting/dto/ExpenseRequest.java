package com.apartmentledger.accounting.dto;

import lombok.Data;
import java.time.LocalDate;
import java.util.UUID;

@Data
public class ExpenseRequest {
    private UUID societyId;
    private UUID categoryId;
    private LocalDate expenseDate;
    private Long amountPaise;
    private String vendor;
    private String description;
    // We will just mock invoice upload by passing a filename for now
    private String invoiceFileName;
}
