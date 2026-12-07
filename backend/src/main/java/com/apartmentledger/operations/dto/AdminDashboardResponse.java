package com.apartmentledger.operations.dto;

import lombok.Data;

@Data
public class AdminDashboardResponse {
    private long totalFlats;
    private long activeResidents;
    private long openComplaints;
    private long totalOverdueAmount; // paise
    private long pendingApprovalCount; // for registrations
}
