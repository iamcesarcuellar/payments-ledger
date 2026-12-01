package com.iamcesarcuellar.ledger.pricing;

import com.iamcesarcuellar.ledger.accounts.HolderKind;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * What an incoming payment credited to a wallet was charged, written once and never changed (ADR 50): its amount
 * equals the {@code net} the wallet keeps plus its {@code charges}, in the order fee, VAT, withholdings. Customers pay
 * nothing. {@code creditedAt} is the instant the prices in effect were read, the instant the payment is credited.
 * {@code releaseDelay} is how long the net stays apart (zero: available at once), from {@code releaseVersionId}.
 * A completed return undoes the charges once: {@code undoneAt} and {@code undoneBy} (the return) say when and by what.
 */
public record ChargeSet(
        UUID paymentId,
        UUID organizationId,
        UUID walletId,
        HolderKind holderKind,
        Rail rail,
        long amount,
        String currency,
        long net,
        Instant creditedAt,
        Duration releaseDelay,
        UUID releaseVersionId,
        List<Charge> charges,
        Instant undoneAt,
        UUID undoneBy) {

    public ChargeSet {
        charges = charges == null ? List.of() : List.copyOf(charges);
    }

    /** What the organization charged: the amount minus the net. */
    public long charged() {
        return amount - net;
    }

    public boolean isUndone() {
        return undoneAt != null;
    }
}
