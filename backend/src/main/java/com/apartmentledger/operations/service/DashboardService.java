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

        return res;
    }

    public ResidentDashboardResponse getResidentDashboard(UUID societyId, UUID flatId, UUID residentId) {
        ResidentDashboardResponse res = new ResidentDashboardResponse();
        
        // Total unpaid amount for the flat in paise
        long unpaidPaise = billRepository.findByFlatId(flatId).stream()
                .filter(b -> !"PAID".equals(b.getStatus()) && !"VOID".equals(b.getStatus()))
                .mapToLong(b -> b.getTotalPaise() - b.getAmountPaidPaise())
                .sum();
        res.setTotalUnpaidAmount(unpaidPaise);

        // Pending complaints for resident
        res.setPendingComplaints(complaintRepository.findByResidentIdOrderByCreatedAtDesc(residentId).stream()
                .filter(c -> "OPEN".equals(c.getStatus()) || "IN_PROGRESS".equals(c.getStatus()))
                .count());

        // Upcoming meetings
        res.setUpcomingMeetings(meetingRepository.findBySocietyIdOrderByScheduledAtAsc(societyId).stream()
                .filter(m -> m.getScheduledAt().isAfter(OffsetDateTime.now()))
                .count());
        
        // Active notices (all active)
        res.setUnreadNotices(noticeRepository.findBySocietyIdOrderByCreatedAtDesc(societyId).stream()
                .filter(n -> !n.isArchived())
                .count());

        return res;
    }
}
