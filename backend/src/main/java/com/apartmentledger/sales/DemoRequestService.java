package com.apartmentledger.sales;

import com.apartmentledger.config.rls.SystemScope;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Saves demo requests and lists them for the platform team. System scope: they belong to no society. */
@Service
@RequiredArgsConstructor
public class DemoRequestService {

    private final DemoRequestRepository repository;

    @Transactional
    @SystemScope
    public DemoRequest save(DemoRequestForm form) {
        return repository.save(DemoRequest.builder()
                .name(form.name().trim())
                .mobile(form.mobile())
                .societyName(form.societyName().trim())
                .city(form.city().trim())
                .flatCount(form.flatCount())
                .createdAt(OffsetDateTime.now())
                .build());
    }

    @Transactional(readOnly = true)
    @SystemScope
    public List<DemoRequest> latest() {
        return repository.findTop200ByOrderByCreatedAtDesc();
    }
}
