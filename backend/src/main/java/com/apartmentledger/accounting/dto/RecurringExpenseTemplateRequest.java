package com.apartmentledger.accounting.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.UUID;

@Data
public class RecurringExpenseTemplateRequest {
    /** Optional: the society comes from the signed-in user; another one is refused. */
    private UUID societyId;
    
    @NotNull
    private UUID categoryId;
    
    @NotBlank
    @Size(max = 100)
    private String title;
    
    @Size(max = 300)
    private String description;
    
    @NotNull
    @Positive
    private Long amountPaise;
    
    @Size(max = 100)
    private String vendorName;
    
    @NotBlank
    @Size(max = 50)
    private String cronExpression;
}
