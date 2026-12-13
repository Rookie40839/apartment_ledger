package com.apartmentledger.auth.approval;

import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.common.Emails;
import com.apartmentledger.config.rls.SystemScope;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FT5: at startup, exactly the admins whose email is in PLATFORM_ADMIN_EMAILS become platform
 * admins (taking an email out of the list takes the role away on the next start).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlatformAdminSync implements ApplicationRunner {

    private final Updater updater;

    @Value("${app.platform-admin-emails:}")
    private String configured;

    @Override
    public void run(ApplicationArguments args) {
        Set<String> emails = parse(configured);
        int marked = updater.sync(emails);
        log.info("Platform admins: {} configured, {} matched an admin account", emails.size(), marked);
    }

    static Set<String> parse(String csv) {
        if (csv == null || csv.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Emails::normalize)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Separate bean so the transaction and the RLS bypass apply (no self-invocation). */
    @Service
    @RequiredArgsConstructor
    public static class Updater {
        private final AdminRepository adminRepository;

        @Transactional
        @SystemScope
        public int sync(Set<String> emails) {
            Set<String> normalized = emails.stream().map(Emails::normalize).collect(Collectors.toSet());
            adminRepository.clearPlatformAdmins();
            return normalized.isEmpty() ? 0 : adminRepository.markPlatformAdmins(normalized);
        }
    }
}
