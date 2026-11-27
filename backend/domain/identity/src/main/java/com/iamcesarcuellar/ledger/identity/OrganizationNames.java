package com.iamcesarcuellar.ledger.identity;

import java.util.Optional;
import java.util.UUID;

/** How other modules read an organization's name, for instance to enroll it in the rail under that name. */
public interface OrganizationNames {

    Optional<String> nameOf(UUID organizationId);
}
