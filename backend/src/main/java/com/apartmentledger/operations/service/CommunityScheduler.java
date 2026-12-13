package com.apartmentledger.operations.service;

import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.rls.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** NB-003: notices past their expiry date are archived at 00:15 IST, society by society. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CommunityScheduler {

    private final SocietyRepository societyRepository;
    private final CommunityService communityService;

    @Scheduled(cron = "0 15 0 * * *", zone = AppTime.ZONE_ID)
    @SchedulerLock(name = "archiveExpiredNotices", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void archiveExpiredNotices() {
        for (Society society : societyRepository.findAll()) {
            TenantContext.setTenantId(society.getId().toString());
            try {
                int archived = communityService.archiveExpiredNotices(society.getId());
                if (archived > 0) {
                    log.info("Archived {} expired notices for society {}", archived, society.getId());
                }
            } catch (RuntimeException e) {
                log.error("Archiving expired notices failed for society {}", society.getId(), e);
            } finally {
                TenantContext.clear();
            }
        }
    }
}
