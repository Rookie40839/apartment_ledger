package com.apartmentledger.accounting.service;

import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.operations.service.NotificationDispatchLog;
import com.apartmentledger.operations.service.NotificationService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Messages from the nightly jobs to every active ADMIN and SUPER_ADMIN of a society, each sent once per day. */
@Slf4j
@Component
@RequiredArgsConstructor
public class CommitteeAlerts {

    static final List<String> ROLES = List.of("ADMIN", "SUPER_ADMIN");

    private final AdminRepository adminRepository;
    private final NotificationService notificationService;
    private final NotificationDispatchLog dispatchLog;
    private final TransactionTemplate transactionTemplate;

    /** {@code kind} and {@code about} together are sent once per admin per day. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void send(UUID societyId, String kind, UUID about, String title, String body, String link) {
        for (Admin admin : adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(societyId, "ACTIVE", ROLES)) {
            if (!dispatchLog.claim(societyId, kind, about, admin.getId(), AppTime.today())) continue;
            notificationService.sendNotification(societyId, admin.getId(), "ADMIN", kind, title, body, link, admin.getEmail());
        }
    }

    /**
     * A nightly job failed for one society. {@code job} reads as in "Last night's late fee run failed".
     * Never throws: the job must go on with the next society.
     */
    public void jobFailed(UUID societyId, String kind, String job) {
        try {
            transactionTemplate.executeWithoutResult(status -> send(societyId, kind, societyId, "A nightly job failed",
                    "Last night's " + job + " failed for your society; the team has been told.", "/admin"));
        } catch (RuntimeException e) {
            log.error("Could not tell society {} that its {} failed", societyId, job, e);
        }
    }
}
