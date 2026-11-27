package com.iamcesarcuellar.ledger.common.ids;

import java.security.SecureRandom;
import java.util.UUID;

/**
 * Who does what. Entries, holds and their resolutions always name who did them, and the kind of actor travels in that
 * identifier (ADR 103): a person is a user's identifier, a UUID version 7; an API token is the token's identifier, a UUID
 * version 8 laid out like a version 7 (its first 48 bits are its creation time in milliseconds); and what no person does
 * (the rail's answers, the worker's jobs) is {@link #SYSTEM}, the nil UUID (ADR 48). What the operation was is told by the
 * record's origin.
 */
public final class Actors {

    /** The system itself: the rail's confirmations and the worker's jobs. */
    public static final UUID SYSTEM = new UUID(0L, 0L);

    private static final SecureRandom RANDOM = new SecureRandom();

    private Actors() {
    }

    /** A new identifier for an API token: version 8, time-ordered like every other identifier. */
    public static UUID newTokenId() {
        long millis = System.currentTimeMillis();
        long randomA = RANDOM.nextInt(1 << 12);
        long mostSignificant = (millis << 16) | (0x8L << 12) | randomA;
        long leastSignificant = (RANDOM.nextLong() & 0x3FFF_FFFF_FFFF_FFFFL) | 0x8000_0000_0000_0000L;
        return new UUID(mostSignificant, leastSignificant);
    }

    /** The kind of actor an identifier names: the system for the nil UUID, a token for version 8, a person otherwise. */
    public static ActorKind kindOf(UUID actorId) {
        if (actorId == null) {
            return null;
        }
        if (SYSTEM.equals(actorId)) {
            return ActorKind.SYSTEM;
        }
        return actorId.version() == 8 ? ActorKind.TOKEN : ActorKind.PERSON;
    }
}
