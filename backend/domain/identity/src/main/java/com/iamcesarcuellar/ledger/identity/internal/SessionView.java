package com.iamcesarcuellar.ledger.identity.internal;

import java.time.Instant;
import java.util.UUID;

/** What a request needs to know about the session it carries, read in one query. */
public record SessionView(
        UUID sessionId, UUID userId, Instant expiresAt, Instant lastSeenAt, String email, String displayName) {
}
