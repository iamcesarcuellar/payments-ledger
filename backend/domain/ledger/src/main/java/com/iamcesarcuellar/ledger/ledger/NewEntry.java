package com.iamcesarcuellar.ledger.ledger;

import java.util.List;
import java.util.UUID;

/**
 * An entry about to be recorded in one organization: two or more lines that balance in each of their
 * currencies. {@code recordedBy} is who records it; {@code origin} is empty for manual entries.
 */
public record NewEntry(UUID organizationId, EntryKind kind, String description, UUID recordedBy, EntryOrigin origin,
        List<NewLine> lines) {

    public NewEntry {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }
}
