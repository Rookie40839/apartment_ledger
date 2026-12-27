package com.apartmentledger.operations;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.entity.Meeting;
import com.apartmentledger.operations.entity.MeetingRsvp;
import com.apartmentledger.operations.entity.Notice;
import com.apartmentledger.operations.repository.MeetingRepository;
import com.apartmentledger.operations.repository.MeetingRsvpRepository;
import com.apartmentledger.operations.repository.NoticeRepository;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** DS3: the additive fields of GET /api/v1/dashboard/resident that the redesigned home screen needs. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class ResidentDashboardIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private BillRepository billRepository;
    @Autowired private NoticeRepository noticeRepository;
    @Autowired private com.apartmentledger.operations.repository.NoticeAcknowledgementRepository acknowledgements;
    @Autowired private MeetingRepository meetingRepository;
    @Autowired private MeetingRsvpRepository rsvpRepository;

    private ResultActions dashboard(Tenant t) throws Exception {
        String token = jwtService.generateAccessToken(t.resident().getId(), t.id(), List.of("RESIDENT"), "RESIDENT",
                t.flat().getId());
        return mockMvc.perform(get("/api/v1/dashboard/resident").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private Bill save(Bill b) {
        return asSystem(() -> billRepository.save(b));
    }

    private Notice notice(Tenant t, String title, int minutesAgo, LocalDate expiry, boolean archived, boolean urgent) {
        return asSystem(() -> noticeRepository.save(Notice.builder().societyId(t.id()).title(title).body("...")
                .expiryDate(expiry).isArchived(archived).isUrgent(urgent).postedBy(t.admin().getId())
                .createdAt(OffsetDateTime.now().minusMinutes(minutesAgo)).build()));
    }

    private Meeting meeting(Tenant t, String title, int daysFromNow) {
        return asSystem(() -> meetingRepository.save(Meeting.builder().societyId(t.id()).title(title).agenda("-")
                .venue("Clubhouse").scheduledAt(AppTime.now().plusDays(daysFromNow).toOffsetDateTime())
                .scheduledBy(t.admin().getId()).build()));
    }

    @Test
    void overdueDetailCountsOnlyUnpaidBillsPastTheirDueDate_oldestFirst() throws Exception {
        Tenant t = fixtures.tenant();
        LocalDate today = AppTime.today();
        Bill oldest = fixtures.bill(t, 250000, today.minusMonths(3).withDayOfMonth(1));
        Bill partial = fixtures.bill(t, 300000, today.minusMonths(2).withDayOfMonth(1));
        partial.setAmountPaidPaise(100000L);
        partial.setStatus("PARTIALLY_PAID");
        save(partial);
        Bill voided = fixtures.bill(t, 999900, today.minusMonths(4).withDayOfMonth(1));
        voided.setStatus("VOID");
        save(voided);
        Bill paid = fixtures.bill(t, 111100, today.minusMonths(5).withDayOfMonth(1));
        paid.setAmountPaidPaise(111100L);
        paid.setStatus("PAID");
        save(paid);
        fixtures.bill(t, 400000, today); // due in 9 days: unpaid but not overdue

        dashboard(t)
                .andExpect(jsonPath("$.totalUnpaidAmount").value(250000 + 200000 + 400000)) // unchanged meaning
                .andExpect(jsonPath("$.overdueAmountPaise").value(250000 + 200000))
                .andExpect(jsonPath("$.overdueBillCount").value(2))
                .andExpect(jsonPath("$.oldestOverdueBill.billId").value(oldest.getId().toString()))
                .andExpect(jsonPath("$.oldestOverdueBill.outstandingPaise").value(250000))
                .andExpect(jsonPath("$.oldestOverdueBill.dueDate").value(oldest.getDueDate().toString()))
                .andExpect(jsonPath("$.oldestOverdueBill.billingMonth").value(oldest.getBillingMonth().toString()))
                .andExpect(jsonPath("$.oldestOverdueBill.daysOverdue").value(ChronoUnit.DAYS.between(oldest.getDueDate(), today)))
                .andExpect(jsonPath("$.oldestOverdueBill.billType").value("MAINTENANCE"));
    }

    @Test
    void aptCodeFlatLabelNextMeetingWithMyRsvpAndLatestThreeNotices() throws Exception {
        Tenant t = fixtures.tenant();
        meeting(t, "Last week's AGM", -7);
        Meeting next = meeting(t, "Water tank cleaning", 2);
        meeting(t, "Diwali planning", 6);
        asSystem(() -> rsvpRepository.save(MeetingRsvp.builder().meetingId(next.getId())
                .residentId(t.resident().getId()).response("MAYBE").updatedAt(OffsetDateTime.now()).build()));

        notice(t, "n1", 40, null, false, false);
        notice(t, "n2", 30, null, false, false);
        notice(t, "n3", 20, AppTime.today(), false, true); // expires today: still visible
        notice(t, "n4", 10, null, false, false);
        notice(t, "expired", 5, AppTime.today().minusDays(1), false, false);
        notice(t, "archived", 1, null, true, false);

        Tenant other = fixtures.tenant(); // another society's notices and meetings never appear
        notice(other, "other-society", 0, null, false, false);
        meeting(other, "Other meeting", 1);

        dashboard(t)
                .andExpect(jsonPath("$.aptCode").value(t.resident().getAptCode()))
                .andExpect(jsonPath("$.flatLabel").value("A-101"))
                .andExpect(jsonPath("$.upcomingMeetings").value(2))
                .andExpect(jsonPath("$.nextMeeting.id").value(next.getId().toString()))
                .andExpect(jsonPath("$.nextMeeting.title").value("Water tank cleaning"))
                .andExpect(jsonPath("$.nextMeeting.venue").value("Clubhouse"))
                .andExpect(jsonPath("$.nextMeeting.myRsvp").value("MAYBE"))
                .andExpect(jsonPath("$.latestNotices", hasSize(3)))
                .andExpect(jsonPath("$.latestNotices[0].title").value("n4"))
                .andExpect(jsonPath("$.latestNotices[1].title").value("n3"))
                .andExpect(jsonPath("$.latestNotices[1].urgent").value(true))
                .andExpect(jsonPath("$.latestNotices[2].title").value("n2"));

        // The other society sees only its own meeting (no RSVP) and its own notice.
        dashboard(other).andExpect(jsonPath("$.nextMeeting.title").value("Other meeting"))
                .andExpect(jsonPath("$.nextMeeting.myRsvp").doesNotExist())
                .andExpect(jsonPath("$.latestNotices", hasSize(1)));
    }

    @Test
    void unreadNoticesAreTheVisibleOnesThisResidentHasNotMarkedAsSeen() throws Exception {
        Tenant t = fixtures.tenant();
        Notice seen = notice(t, "seen", 5, null, false, false);
        notice(t, "new", 4, null, false, false);
        notice(t, "expired", 3, AppTime.today().minusDays(1), false, false);
        notice(t, "archived", 2, null, true, false);
        dashboard(t).andExpect(jsonPath("$.unreadNotices").value(2));

        asSystem(() -> acknowledgements.save(com.apartmentledger.operations.entity.NoticeAcknowledgement.builder()
                .noticeId(seen.getId()).societyId(t.id()).userId(t.resident().getId()).build()));
        dashboard(t).andExpect(jsonPath("$.unreadNotices").value(1));
    }

    @Test
    void aNewSocietyGetsEmptyValuesNotErrors() throws Exception {
        Tenant t = fixtures.tenant();
        dashboard(t)
                .andExpect(jsonPath("$.totalUnpaidAmount").value(0))
                .andExpect(jsonPath("$.overdueAmountPaise").value(0))
                .andExpect(jsonPath("$.overdueBillCount").value(0))
                .andExpect(jsonPath("$.oldestOverdueBill").doesNotExist())
                .andExpect(jsonPath("$.nextMeeting").doesNotExist())
                .andExpect(jsonPath("$.latestNotices", hasSize(0)));
    }
}
