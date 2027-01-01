package com.apartmentledger.operations.dto;

import lombok.Data;
import java.util.Map;
import java.util.UUID;

@Data
public class HelpdeskAnalyticsResponse {
    private UUID societyId;
    private long totalComplaints;
    private long openComplaints;
    private long inProgressComplaints;
    private long resolvedComplaints;
    private long closedComplaints;
    private Map<UUID, Long> openComplaintsByCategory;
    private Double averageResolutionTimeHours;
}
