package com.iamcesarcuellar.ledger.identity;

import java.time.Instant;
import java.util.UUID;

/**
 * Published when an organization is created, inside the transaction that creates it and before it
 * commits. Listeners run synchronously in that transaction (a plain {@code @EventListener}, never an
 * after-commit one), so whatever they write commits or rolls back together with the organization.
 * The organization's row is already in the database when the event is published.
 */
public record OrganizationCreated(UUID organizationId, Instant createdAt) {
}
