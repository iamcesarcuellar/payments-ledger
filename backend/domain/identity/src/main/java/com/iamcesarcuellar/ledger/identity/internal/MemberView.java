package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.identity.Role;
import java.time.Instant;
import java.util.UUID;

/** A member of an organization, with the role they hold in it. */
public record MemberView(UUID userId, String email, String displayName, Role role, Instant joinedAt) {
}
