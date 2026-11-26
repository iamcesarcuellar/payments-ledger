package com.iamcesarcuellar.ledger.ledger;

import java.util.UUID;

/**
 * A line of an entry about to be recorded: a posting account, a side and a positive amount in integers
 * of the minor unit of {@code currency}, which must be the account's currency.
 */
public record NewLine(UUID accountId, Side side, long amount, String currency) {
}
