package com.iamcesarcuellar.ledger.webhooks;

import java.util.UUID;

/**
 * What the organization's webhooks have that asks for attention (ADR 117), for the dashboard: destinations disabled and
 * deliveries that failed for good. Read from the webhooks' own schema; counts only, never an address.
 */
public interface WebhookAttention {

    record Attention(long disabledDestinations, long failedDeliveries) {
    }

    Attention attention(UUID organizationId);
}
