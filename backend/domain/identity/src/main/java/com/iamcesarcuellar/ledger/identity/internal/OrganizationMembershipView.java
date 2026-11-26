package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.identity.Role;
import java.time.Instant;
import java.util.UUID;

/** An organization seen from one of its members. */
public record OrganizationMembershipView(UUID organizationId, String name, Role role, Instant createdAt) {
}
