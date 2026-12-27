package com.apartmentledger.common.audit;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Aspect
@Component
@RequiredArgsConstructor
@Slf4j
public class AuditAspect {

    /** Arguments that say who acts and where; the row has its own columns for them. */
    private static final Set<String> WHO = Set.of("societyId", "adminId", "actorId", "reviewerId", "userId");

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    @AfterReturning(pointcut = "@annotation(auditable)", returning = "result")
    public void logAuditActivity(JoinPoint joinPoint, Auditable auditable, Object result) {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            
            UUID actorId = null;
            String actorType = "SYSTEM";
            String actorRole = null;
            UUID societyId = null;

            if (authentication != null && authentication.getPrincipal() instanceof ApartmentLedgerPrincipal principal) {
                actorId = principal.userId();
                actorType = principal.userType();
                actorRole = principal.role();
                societyId = principal.societyId();
            }

            if (societyId == null) {
                log.warn("Cannot audit action without societyId context. Module: {}, Action: {}", auditable.module(), auditable.action());
                return;
            }

            if (actorId == null) {
                // If system process within society context
                actorId = UUID.fromString("00000000-0000-0000-0000-000000000000"); 
            }

            String recordType = null;
            UUID recordId = null;

            if (result != null) {
                recordType = result.getClass().getSimpleName();
                recordId = idOf(result);
            }

            // Many actions return nothing: the arguments then say which record it was.
            Map<String, Object> details = details(joinPoint);
            if (result == null) {
                for (Map.Entry<String, Object> d : details.entrySet()) {
                    // The last id is the most specific: (flatId, residentId) is about the resident.
                    if (d.getValue() instanceof UUID id) {
                        recordId = id;
                        String name = d.getKey().substring(0, d.getKey().length() - 2);
                        recordType = Character.toUpperCase(name.charAt(0)) + name.substring(1);
                    }
                }
            }

            AuditLog auditLog = AuditLog.builder()
                    .societyId(societyId)
                    .actorId(actorId)
                    .actorType(actorType)
                    .actorRole(actorRole)
                    .module(auditable.module())
                    .action(auditable.action())
                    .recordType(recordType)
                    .recordId(recordId)
                    .newValue(details.isEmpty() ? null : objectMapper.writeValueAsString(details))
                    .isEnhanced(true)
                    .build();

            auditLogRepository.save(auditLog);
            log.debug("Audit log saved for Action: {}", auditable.action());

        } catch (Exception e) {
            log.error("Failed to save audit log for method: {}", joinPoint.getSignature().getName(), e);
        }
    }

    /** The id of an entity (getId) or a record (id); null when it has none. */
    private static UUID idOf(Object result) {
        for (String accessor : new String[] {"getId", "id"}) {
            try {
                if (result.getClass().getMethod(accessor).invoke(result) instanceof UUID id) {
                    return id;
                }
            } catch (ReflectiveOperationException ignored) {
                // No such accessor
            }
        }
        return null;
    }

    /** What the action was about: ids, the amount and the reason. Only these, so no request text or secret is copied. */
    private static Map<String, Object> details(JoinPoint joinPoint) {
        Map<String, Object> details = new LinkedHashMap<>();
        String[] names = ((MethodSignature) joinPoint.getSignature()).getParameterNames();
        Object[] args = joinPoint.getArgs();
        for (int i = 0; names != null && i < names.length; i++) {
            String name = names[i];
            boolean record = args[i] instanceof UUID && name.endsWith("Id") && !WHO.contains(name);
            boolean amount = args[i] instanceof Long && name.equals("amountPaise");
            boolean reason = args[i] instanceof String && name.toLowerCase(java.util.Locale.ROOT).endsWith("reason");
            if (record || amount || reason) {
                details.put(name, args[i]);
            }
        }
        return details;
    }
}
