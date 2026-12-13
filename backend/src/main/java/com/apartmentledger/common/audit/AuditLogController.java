package com.apartmentledger.common.audit;

import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.config.security.SecurityUtils;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

// Auditor is explicitly included here — per the SRS, Auditor has read-only
// access to audit logs and all financial records.
@RestController
@RequestMapping(value = "/api/v1/admin/audit", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'AUDITOR')")
public class AuditLogController {

    static final int DEFAULT_PAGE_SIZE = 200;
    static final int MAX_PAGE_SIZE = 500;
    public static final String TOTAL_COUNT_HEADER = "X-Total-Count";

    private final AuditLogRepository auditLogRepository;

    /**
     * AL-003: the caller's society's audit log, newest first, optionally filtered. from and to are
     * IST dates, both inclusive. The society always comes from the JWT: the legacy /{societyId}
     * form only accepts the caller's own society (403 otherwise), for SUPER_ADMIN too.
     * The total number of matching rows is in the X-Total-Count header.
     */
    @GetMapping(value = {"", "/{societyId}"})
    public ResponseEntity<List<AuditLog>> getAuditLogs(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @PathVariable(required = false) UUID societyId,
            @RequestParam(required = false) UUID actorId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String module,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + DEFAULT_PAGE_SIZE) int size) {
        SecurityUtils.validateSocietyAccess(principal, societyId);
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException("page must be 0 or more and size between 1 and " + MAX_PAGE_SIZE);
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("from must not be after to");
        }
        Page<AuditLog> result = auditLogRepository.findAll(
                filter(principal.societyId(), actorId, action, module, from, to),
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return ResponseEntity.ok()
                .header(TOTAL_COUNT_HEADER, String.valueOf(result.getTotalElements()))
                .body(result.getContent());
    }

    static Specification<AuditLog> filter(UUID societyId, UUID actorId, String action, String module,
                                          LocalDate from, LocalDate to) {
        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(root.get("societyId"), societyId));
            if (actorId != null) {
                where.add(cb.equal(root.get("actorId"), actorId));
            }
            if (action != null && !action.isBlank()) {
                where.add(cb.equal(cb.upper(root.get("action")), action.trim().toUpperCase(Locale.ROOT)));
            }
            if (module != null && !module.isBlank()) {
                where.add(cb.equal(cb.upper(root.get("module")), module.trim().toUpperCase(Locale.ROOT)));
            }
            if (from != null) {
                where.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from.atStartOfDay(AppTime.ZONE).toOffsetDateTime()));
            }
            if (to != null) {
                where.add(cb.lessThan(root.get("createdAt"), to.plusDays(1).atStartOfDay(AppTime.ZONE).toOffsetDateTime()));
            }
            return cb.and(where.toArray(new Predicate[0]));
        };
    }
}
