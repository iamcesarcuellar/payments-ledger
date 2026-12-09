package com.iamcesarcuellar.ledger.common.problem;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The problem types an operation of the API can answer besides the common ones, each by its identifier in
 * docs/api/problems.md: the common ones are those of the operation's kind (its credentials, its permission, its
 * organization, its body, its parameters and its idempotency key), which the API reference lists once. Documentation
 * only: the OpenAPI document carries the list as {@code x-problems}, and {@code make lint} fails when an identifier is
 * not in the catalog or an operation has no list (ADR 287). An empty list says the operation has none of its own.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface ApiProblems {

    /** The identifiers, in the order the reference lists them. */
    String[] value();
}
