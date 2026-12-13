package com.apartmentledger.operations.service;

import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.operations.dto.AdminDashboardResponse;
import com.apartmentledger.operations.dto.ResidentDashboardResponse;
import com.apartmentledger.operations.repository.ComplaintRepository;
import com.apartmentledger.operations.repository.MeetingRepository;
import com.apartmentledger.operations.repository.NoticeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private final FlatRepository flatRepository;
    private final ResidentRepository residentRepository;
    private final com.apartmentledger.auth.repository.AdminRepository adminRepository;
    private final ComplaintRepository complaintRepository;
    private final BillRepository billRepository;
    private final MeetingRepository meetingRepository;
    private final NoticeRepository noticeRepository;
    private final com.apartmentledger.operations.repository.MeetingRsvpRepository meetingRsvpRepository;
    private final AdminDashboardQueries adminDashboardQueries;

    public AdminDashboardResponse getAdminDashboard(UUID societyId) {
        AdminDashboardResponse res = new AdminDashboardResponse();
        
        res.setTotalFlats(flatRepository.countBySocietyId(societyId));
        res.setActiveResidents(residentRepository.countBySocietyIdAndStatus(societyId, "ACTIVE"));
        
        // Count open complaints
        res.setOpenComplaints(complaintRepository.findBySocietyIdOrderByCreatedAtDesc(societyId).stream()
                .filter(c -> "OPEN".equals(c.getStatus()) || "IN_PROGRESS".equals(c.getStatus()))
                .count());

        // Sum overdue amount in paise (bills with status PENDING or OVERDUE and past due date)
        long totalOverduePaise = billRepository.findBySocietyId(societyId).stream()
                .filter(b -> (!"PAID".equals(b.getStatus()) && !"VOID".equals(b.getStatus())))
                .filter(b -> b.getDueDate().isBefore(com.apartmentledger.common.AppTime.today()))
                .mapToLong(b -> b.getTotalPaise() - b.getAmountPaidPaise())
                .sum();
        res.setTotalOverdueAmount(totalOverduePaise);
        
        // FT5/FT6: what the approvals queue shows, residents and invited admins waiting for approval.
        res.setPendingApprovalCount(
                residentRepository.findBySocietyIdAndStatusOrderByCreatedAtAsc(societyId, "PENDING_APPROVAL").size()
                + adminRepository.findBySocietyIdAndStatusOrderByCreatedAtAsc(societyId, "PENDING_APPROVAL").size());

        // DS4: hero, trend, ageing, expenses against budget and pending actions.
        adminDashboardQueries.fill(res, societyId, com.apartmentledger.common.AppTime.today());
        return res;
    }

    public ResidentDashboardResponse getResidentDashboard(UUID societyId, UUID flatId, UUID residentId) {
        ResidentDashboardResponse res = new ResidentDashboardResponse();
        
        // Total unpaid amount for the flat in paise. Bills are read for this society only.
        java.util.List<com.apartmentledger.accounting.entity.Bill> unpaid = (flatId == null ? java.util.List.<com.apartmentledger.accounting.entity.Bill>of()
                : billRepository.findByFlatId(flatId)).stream()
                .filter(b -> societyId.equals(b.getSocietyId()))
                .filter(b -> !"PAID".equals(b.getStatus()) && !"VOID".equals(b.getStatus()))
                .toList();
        res.setTotalUnpaidAmount(unpaid.stream().mapToLong(b -> b.getTotalPaise() - b.getAmountPaidPaise()).sum());

        // DS3: overdue detail, the same rule as the admin dashboard.
        java.time.LocalDate today = com.apartmentledger.common.AppTime.today();
        java.util.List<com.apartmentledger.accounting.entity.Bill> overdue = unpaid.stream()
                .filter(b -> b.getDueDate().isBefore(today))
                .sorted(java.util.Comparator.comparing(com.apartmentledger.accounting.entity.Bill::getDueDate))
                .toList();
        res.setOverdueBillCount(overdue.size());
        res.setOverdueAmountPaise(overdue.stream().mapToLong(b -> b.getTotalPaise() - b.getAmountPaidPaise()).sum());
        if (!overdue.isEmpty()) {
            var b = overdue.get(0);
            res.setOldestOverdueBill(new ResidentDashboardResponse.OverdueBill(b.getId(), b.getBillingMonth(), b.getDueDate(),
                    b.getTotalPaise() - b.getAmountPaidPaise(),
                    java.time.temporal.ChronoUnit.DAYS.between(b.getDueDate(), today), b.getBillType()));
        }

        // DS3: who and where.
        residentRepository.findById(residentId).filter(r -> societyId.equals(r.getSocietyId()))
                .ifPresent(r -> res.setAptCode(r.getAptCode()));
        if (flatId != null) {
            flatRepository.findById(flatId).filter(f -> societyId.equals(f.getSocietyId()))
                    .ifPresent(f -> res.setFlatLabel(
                            (f.getBlock() == null || f.getBlock().isBlank() ? "" : f.getBlock().trim() + "-") + f.getFlatNumber()));
        }

        // Pending complaints for resident
        res.setPendingComplaints(complaintRepository.findByResidentIdOrderByCreatedAtDesc(residentId).stream()
                .filter(c -> "OPEN".equals(c.getStatus()) || "IN_PROGRESS".equals(c.getStatus()))
                .count());

        // Upcoming meetings
        OffsetDateTime now = OffsetDateTime.now();
        java.util.List<com.apartmentledger.operations.entity.Meeting> upcoming = meetingRepository
                .findBySocietyIdOrderByScheduledAtAsc(societyId).stream()
                .filter(m -> m.getScheduledAt().isAfter(now))
                .toList();
        res.setUpcomingMeetings(upcoming.size());
        if (!upcoming.isEmpty()) {
            var m = upcoming.get(0);
            String rsvp = meetingRsvpRepository.findByMeetingIdAndResidentId(m.getId(), residentId)
                    .map(com.apartmentledger.operations.entity.MeetingRsvp::getResponse).orElse(null);
            res.setNextMeeting(new ResidentDashboardResponse.NextMeeting(m.getId(), m.getTitle(), m.getScheduledAt(), m.getVenue(), rsvp));
        }
        
        // Active notices (all active)
        res.setUnreadNotices(noticeRepository.findBySocietyIdOrderByCreatedAtDesc(societyId).stream()
                .filter(n -> !n.isArchived())
                .count());

        // DS3: the newest 3 notices the resident can see in the notices list.
        res.setLatestNotices(noticeRepository.findVisible(societyId, today).stream().limit(3)
                .map(n -> new ResidentDashboardResponse.NoticeSummary(n.getId(), n.getTitle(), n.isUrgent(), n.getCreatedAt()))
                .toList());

        return res;
    }
}
