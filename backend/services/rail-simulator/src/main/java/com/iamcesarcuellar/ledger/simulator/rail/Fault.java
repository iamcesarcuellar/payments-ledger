package com.iamcesarcuellar.ledger.simulator.rail;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * A fault that can be switched on: for the next operation it applies to, or until it is switched off. Seconds
 * count for the two kinds of slowness, copies for duplicates.
 */
public record Fault(String kind, String mode, int seconds, int copies, Instant updatedAt) {

    public static final String REJECT = "reject";
    public static final String SLOW_DELIVERY = "slow_delivery";
    public static final String SLOW_CONFIRMATION = "slow_confirmation";
    public static final String DUPLICATE = "duplicate";
    public static final String DROP_RESPONSE = "drop_response";
    public static final String DROP_CONFIRMATION = "drop_confirmation";

    public static final List<String> KINDS = List.of(REJECT, SLOW_DELIVERY, SLOW_CONFIRMATION, DUPLICATE, DROP_RESPONSE,
            DROP_CONFIRMATION);
    public static final Set<String> MODES = Set.of("off", "next", "on");
    /** What a return can suffer: being rejected, and its answer arriving late or not at all. */
    public static final List<String> FOR_RETURNS = List.of(REJECT, SLOW_CONFIRMATION, DROP_CONFIRMATION);
}
