package com.apartmentledger.config.rls;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;

/**
 * Opens the system scope before the method runs. Ordered first so it wraps
 * {@code @Transactional}: the transaction's connection is checked out after the scope is set.
 */
@Aspect
@Component
public class SystemScopeAspect implements Ordered {

    @Around("@annotation(com.apartmentledger.config.rls.SystemScope) "
            + "|| @within(com.apartmentledger.config.rls.SystemScope)")
    public Object runInSystemScope(ProceedingJoinPoint joinPoint) throws Throwable {
        TenantContext.enterSystemScope();
        try {
            return joinPoint.proceed();
        } finally {
            TenantContext.exitSystemScope();
        }
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
