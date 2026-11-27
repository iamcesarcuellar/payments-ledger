package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.HolderDocument;
import com.iamcesarcuellar.ledger.accounts.HolderKind;
import java.util.UUID;

/**
 * A customer or a merchant, known by a reference that is unique inside the organization, with its identity
 * document once one is given.
 */
public record HolderView(UUID id, HolderKind kind, String name, String externalReference, HolderDocument document) {
}
