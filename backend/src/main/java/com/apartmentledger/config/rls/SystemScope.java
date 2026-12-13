package com.apartmentledger.config.rls;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Runs the annotated method (or every method of the annotated class) with row-level security
 * bypassed. Use it only where no tenant can be known yet or the work is cross-tenant by nature:
 * login, token refresh, registration, public invite lookup, payment webhooks, startup seeding.
 * Every use is a place where a bug could read another society's data, so keep the annotated
 * method as small as possible and do not put it on anything an authenticated tenant calls.
 *
 * <p>Applied through Spring AOP, so it only takes effect when the method is called through the
 * Spring proxy (from another bean), not from within the same class.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.TYPE})
public @interface SystemScope {
}
