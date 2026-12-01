package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Origin;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * An entry as the list shows it: without its lines, with what it moves in each currency (its debits), and the seal that
 * holds it (null while it waits for one).
 */
public record EntrySummary(
        UUID id,
        EntryKind kind,
        String description,
        Instant recordedAt,
        UUID recordedBy,
        Origin origin,
        UUID reverses,
        UUID reversedBy,
        int lineCount,
        List<CurrencyAmount> totals,
        Long sealNumber) {

    /** An amount in integers of a currency's minor unit. */
    public record CurrencyAmount(String currency, long amount) {}
}
