package com.iamcesarcuellar.ledger.identity.internal;

import java.util.List;
import java.util.UUID;

public record MeView(UUID userId, String email, String displayName, List<OrganizationMembershipView> organizations) {
}
