package com.iamcesarcuellar.ledger.identity.internal;

/** A token just created, with its secret: the only moment the secret exists outside the system that keeps it. */
public record IssuedToken(ApiTokenView token, String secret) {
}
