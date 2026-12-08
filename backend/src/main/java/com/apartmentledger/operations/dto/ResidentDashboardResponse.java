package com.apartmentledger.operations.dto;

import lombok.Data;

@Data
public class ResidentDashboardResponse {
    private long totalUnpaidAmount; // paise
    private long pendingComplaints;
    private long upcomingMeetings;
    private long unreadNotices;
}
