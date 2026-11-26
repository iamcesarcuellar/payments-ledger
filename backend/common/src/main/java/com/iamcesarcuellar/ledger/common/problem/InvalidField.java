package com.iamcesarcuellar.ledger.common.problem;

/**
 * One entry of the {@code errors} extension member of an invalid-request problem.
 *
 * @param pointer JSON Pointer (RFC 6901) to the offending member of the request body
 * @param code    the constraint that failed, stable enough for clients to translate
 * @param detail  an English explanation for developers
 */
public record InvalidField(String pointer, String code, String detail) {
}
