package com.iamcesarcuellar.ledger.testing;

import java.util.UUID;

/** Idempotency keys for the tests: a fresh one per operation, as a client draws them. */
public final class Keys {

    private Keys() {
    }

    public static String fresh() {
        return "test-" + UUID.randomUUID();
    }
}
