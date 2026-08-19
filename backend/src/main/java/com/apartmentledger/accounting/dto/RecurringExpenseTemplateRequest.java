package com.apartmentledger.accounting.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.UUID;

@Data
public class RecurringExpenseTemplateRequest {
    @NotNull
    private UUID societyId;
    
    @NotNull
    private UUID categoryId;
    
    @NotBlank
    private String title;
    
    private String description;
    
    @NotNull
    private Long amountPaise;
    
    private String vendorName;
    
    @NotBlank
    private String cronExpression;
}
