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

import java.util.UUID;

@Aspect
@Component
@RequiredArgsConstructor
@Slf4j
public class AuditAspect {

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
                try {
                    // Try to extract 'id' if the result has a getId() method returning UUID
                    java.lang.reflect.Method getIdMethod = result.getClass().getMethod("getId");
                    Object idValue = getIdMethod.invoke(result);
                    if (idValue instanceof UUID) {
                        recordId = (UUID) idValue;
                    }
                } catch (Exception ignored) {
                    // Result doesn't have a getId() method or it's not accessible/UUID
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
                    .isEnhanced(true)
                    .build();

            auditLogRepository.save(auditLog);
            log.debug("Audit log saved for Action: {}", auditable.action());

        } catch (Exception e) {
            log.error("Failed to save audit log for method: {}", joinPoint.getSignature().getName(), e);
        }
    }
}
