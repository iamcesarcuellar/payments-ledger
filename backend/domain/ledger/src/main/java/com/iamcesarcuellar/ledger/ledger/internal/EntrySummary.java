package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.EntryOrigin;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** An entry as the list shows it: without its lines, with what it moves in each currency (its debits). */
public record EntrySummary(UUID id, EntryKind kind, String description, Instant recordedAt, UUID recordedBy,
        EntryOrigin origin, UUID reverses, UUID reversedBy, int lineCount, List<CurrencyAmount> totals) {

    /** An amount in integers of a currency's minor unit. */
    public record CurrencyAmount(String currency, long amount) {
    }
}
