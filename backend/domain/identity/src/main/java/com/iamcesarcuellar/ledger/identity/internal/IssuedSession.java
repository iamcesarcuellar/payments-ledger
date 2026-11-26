package com.iamcesarcuellar.ledger.identity.internal;

import java.time.Instant;
import java.util.UUID;

/** A session just opened. The token is returned once, to be placed in the cookie, and never stored. */
public record IssuedSession(UUID sessionId, String token, Instant expiresAt) {
}
