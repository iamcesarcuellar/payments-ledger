package com.iamcesarcuellar.ledger.identity;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks an operation that a person does for themselves and no API token may call, whatever its scopes (ADR 102): the
 * signed-in user's profile and organizations, and creating an organization. A token is answered 403 person-required.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface PersonOnly {
}
