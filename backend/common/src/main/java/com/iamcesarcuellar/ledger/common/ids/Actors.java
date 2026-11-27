package com.iamcesarcuellar.ledger.common.ids;

import java.util.UUID;

/**
 * Who does what no person does. Entries, holds and their resolutions always name who did them; when the
 * instant-payment rail's answer or a background job does it, that is {@link #SYSTEM}, the nil UUID, which
 * no user ever has. What the operation was is told by the record's origin.
 */
public final class Actors {

    /** The system itself: the rail's confirmations and the worker's jobs. */
    public static final UUID SYSTEM = new UUID(0L, 0L);

    private Actors() {
    }
}
