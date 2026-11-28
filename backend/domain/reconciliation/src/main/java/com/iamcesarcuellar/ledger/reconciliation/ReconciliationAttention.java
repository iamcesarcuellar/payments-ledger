package com.iamcesarcuellar.ledger.reconciliation;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * What the reconciliation has that asks for attention (ADR 117), for the dashboard: the open differences, and the
 * adjustments waiting for a decision with who proposed each, so that whoever reads can tell which they may approve
 * themselves (never their own, nor one their own token proposed). Read from the reconciliation's own schema.
 */
public interface ReconciliationAttention {

    /** The open differences (how many, since when the oldest) and the proposers of the adjustments that wait. */
    record Attention(boolean enrolled, long openDifferences, Instant oldestOpenAt, List<UUID> pendingProposers) {
    }

    Attention attention(UUID organizationId);
}
