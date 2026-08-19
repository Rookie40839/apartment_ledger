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

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private final FlatRepository flatRepository;
    private final ResidentRepository residentRepository;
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

        // Sum overdue amount (bills with status PENDING or OVERDUE and past due date)
        BigDecimal totalOverdue = billRepository.findBySocietyId(societyId).stream()
                .filter(b -> (!"PAID".equals(b.getStatus()) && !"VOID".equals(b.getStatus())))
                .filter(b -> b.getDueDate().isBefore(java.time.LocalDate.now()))
                .map(b -> new BigDecimal(b.getTotalPaise() - b.getAmountPaidPaise()).divide(new BigDecimal(100)))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        res.setTotalOverdueAmount(totalOverdue);
        
        // Pending approval count (if we have a mechanism for it, e.g., inactive residents waiting for approval)
        // For now, let's say it's residents with isActive = false but are not deleted
        res.setPendingApprovalCount(residentRepository.findBySocietyId(societyId).stream()
                .filter(r -> !"ACTIVE".equals(r.getStatus())) // Assuming inactive means pending
                .count());

        return res;
    }

    public ResidentDashboardResponse getResidentDashboard(UUID societyId, UUID flatId, UUID residentId) {
        ResidentDashboardResponse res = new ResidentDashboardResponse();
        
        // Total unpaid amount for the flat
        BigDecimal unpaid = billRepository.findByFlatId(flatId).stream()
                .filter(b -> !"PAID".equals(b.getStatus()) && !"VOID".equals(b.getStatus()))
                .map(b -> new BigDecimal(b.getTotalPaise() - b.getAmountPaidPaise()).divide(new BigDecimal(100)))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        res.setTotalUnpaidAmount(unpaid);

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
