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
    /** S3 key returned by GET /expenses/invoice-upload-url after the client uploaded the file. */
    private String invoiceS3Key;
}
