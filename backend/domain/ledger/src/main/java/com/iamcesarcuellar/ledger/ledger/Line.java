package com.iamcesarcuellar.ledger.ledger;

import java.util.UUID;

/** A recorded line, numbered from 1 in the order the entry listed it. */
public record Line(int number, UUID accountId, Side side, long amount, String currency) {
}
