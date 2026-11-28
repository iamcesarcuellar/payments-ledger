package com.iamcesarcuellar.ledger.common.invariants;

import java.util.List;
import java.util.UUID;

/** Every organization whose data the invariants cover: the ones whose chart has a balance in the ledger. */
public interface InvariantOrganizations {

    List<UUID> all();
}
