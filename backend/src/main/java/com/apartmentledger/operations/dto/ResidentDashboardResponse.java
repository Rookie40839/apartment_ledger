package com.apartmentledger.operations.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import lombok.Data;

@Data
public class ResidentDashboardResponse {
    private long totalUnpaidAmount; // paise
    private long pendingComplaints;
    private long upcomingMeetings;
    private long unreadNotices;

    // DS3 (additive): what the redesigned home screen shows.
    private String aptCode;
    /** "A-101", or the flat number alone when the flat has no block. */
    private String flatLabel;
    /** Unpaid, not void, due before today (IST); the same rule as the admin dashboard. */
    private long overdueAmountPaise;
    private long overdueBillCount;
    /** The oldest overdue bill, or null when nothing is overdue. */
    private OverdueBill oldestOverdueBill;
    /** The next meeting from now, with the caller's RSVP, or null. */
    private NextMeeting nextMeeting;
    /** Up to 3 visible notices, newest first (same visibility as the notices list). */
    private List<NoticeSummary> latestNotices = List.of();

    public record OverdueBill(UUID billId, LocalDate billingMonth, LocalDate dueDate, long outstandingPaise,
                              long daysOverdue, String billType) {}

    /** [myRsvp] is ATTENDING, NOT_ATTENDING or MAYBE, or null when the caller has not answered. */
    public record NextMeeting(UUID id, String title, OffsetDateTime scheduledAt, String venue, String myRsvp) {}

    public record NoticeSummary(UUID id, String title, boolean urgent, OffsetDateTime createdAt) {}
}
