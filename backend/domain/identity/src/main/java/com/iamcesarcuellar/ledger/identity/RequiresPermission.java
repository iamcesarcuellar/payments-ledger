package com.iamcesarcuellar.ledger.identity;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The permission an operation of the API asks for (ADR 112, 113): the OpenAPI document shows it in each operation, and
 * says which credentials may call it (a session, or an API token with that scope unless only a person may hold it). It is
 * checked before the request's content is read, so a caller without it is answered 403 whatever the body holds; the
 * service checks it again where it always did ({@link ActiveOrganization#require}). {@code also} names the permissions
 * some requests of the operation ask for besides, which only the service checks.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresPermission {

    Permission value();

    Permission[] also() default {};
}
