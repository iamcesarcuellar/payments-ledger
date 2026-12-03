package com.iamcesarcuellar.ledger.identity;

import java.util.UUID;

/**
 * The organization's security trail (ADR 181), for what another module decides and the trail keeps: today the decisions
 * on reconciliation adjustments. A row is written in the transaction of the decision, so a decision that rolls back
 * leaves none. Served by the API only: the worker decides nothing a person decides.
 */
public interface SecurityTrail {

    /** The active person approved ({@code approved}) or rejected the adjustment. */
    void adjustmentDecided(ActiveOrganization active, UUID adjustmentId, boolean approved);
}
