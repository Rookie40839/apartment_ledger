package com.apartmentledger.operations.dto;

import lombok.Data;
import java.math.BigDecimal;

@Data
public class AdminDashboardResponse {
    private long totalFlats;
    private long activeResidents;
    private long openComplaints;
    private BigDecimal totalOverdueAmount;
    private long pendingApprovalCount; // for registrations
}
