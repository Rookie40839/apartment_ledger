package com.apartmentledger.accounting.dto;

import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

@Data
public class RecordPaymentRequest {
    private UUID societyId;
    private UUID billId;
    private Long amountPaise;
    private String paymentMethod;
    private LocalDate paymentDate;
    private String referenceId;
    private String notes;
    /** L1: the late fees the form said this would remove (payments/offline/preview). */
    private Long expectedLateFeeRemovedPaise;
}
