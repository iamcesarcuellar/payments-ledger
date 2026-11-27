package com.iamcesarcuellar.ledger.identity;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Documents, on an operation of the API, the permission it asks for (ADR 112): the OpenAPI document shows it in each
 * operation, and says which credentials may call it (a session, or an API token with that scope unless only a person may
 * hold it). The check itself stays where it always was, in the service ({@link ActiveOrganization#require}); this only
 * tells it. {@code also} names the permissions some requests of the operation ask for besides.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresPermission {

    Permission value();

    Permission[] also() default {};
}
