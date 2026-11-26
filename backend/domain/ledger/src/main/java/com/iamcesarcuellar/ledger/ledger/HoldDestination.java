package com.iamcesarcuellar.ledger.ledger;

import java.util.UUID;

/**
 * Where part of a capture goes: a posting account of the organization other than the held one, in the
 * hold's currency, credited with {@code amount} in integers of its minor unit.
 */
public record HoldDestination(UUID accountId, long amount) {
}
