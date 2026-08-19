package com.apartmentledger.operations.dto;

import lombok.Data;
import java.math.BigDecimal;

@Data
public class ResidentDashboardResponse {
    private BigDecimal totalUnpaidAmount;
    private long pendingComplaints;
    private long upcomingMeetings;
    private long unreadNotices;
}
