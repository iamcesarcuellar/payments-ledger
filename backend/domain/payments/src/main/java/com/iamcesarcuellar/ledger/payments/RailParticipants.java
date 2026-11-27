package com.iamcesarcuellar.ledger.payments;

import java.util.Optional;
import java.util.UUID;

/**
 * How other modules learn an organization's participant in the simulator: payouts take it as the organization's
 * identity at the simulated bank, which lives in the same simulator (ADR 67). An organization is enrolled the first
 * time any module needs it, once.
 */
public interface RailParticipants {

    /** The organization's participant, enrolling it first when needed; no database transaction may be open meanwhile. */
    String ensureEnrolled(UUID organizationId);

    Optional<String> participantOf(UUID organizationId);
}
