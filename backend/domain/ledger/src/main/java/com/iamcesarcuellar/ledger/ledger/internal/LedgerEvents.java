package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.EventCatalog.EventType;
import com.iamcesarcuellar.ledger.common.events.Outbox;
import com.iamcesarcuellar.ledger.ledger.Entry;
import com.iamcesarcuellar.ledger.ledger.Hold;
import com.iamcesarcuellar.ledger.ledger.HoldStatus;
import com.iamcesarcuellar.ledger.ledger.Line;
import com.iamcesarcuellar.ledger.ledger.Origin;
import com.iamcesarcuellar.ledger.ledger.events.HoldChanged;
import com.iamcesarcuellar.ledger.ledger.events.MovementRecorded;
import com.iamcesarcuellar.ledger.ledger.events.MovementRecorded.OriginRef;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The ledger's events (ADR 71), written through the outbox in the transaction of their fact: one {@code
 * movement.recorded} for each line of each entry, keyed by the line's account, and one event for each change of a hold,
 * keyed by the held account. Both are written after the locks of the balances they touch are taken, so the events of an
 * account that entries lock come out in the order of its entries and holds (ADR 74).
 */
@Component
public class LedgerEvents {

    private final Outbox outbox;

    public LedgerEvents(Outbox outbox) {
        this.outbox = outbox;
    }

    /** One movement for each line of the entry, in the order of its lines. */
    void movements(Entry entry) {
        for (Line line : entry.lines()) {
            outbox.append(
                    EventCatalog.MOVEMENT_RECORDED,
                    entry.organizationId(),
                    line.accountId(),
                    new MovementRecorded(
                            entry.id(),
                            line.number(),
                            entry.lines().size(),
                            line.accountId(),
                            line.side().code(),
                            line.amount(),
                            line.currency(),
                            entry.kind().code(),
                            origin(entry.origin()),
                            entry.reverses(),
                            entry.recordedAt()));
        }
    }

    /**
     * A seal of the organization's ledger (ADR 108), keyed by the organization: every seal of one organization lands in
     * one partition of the seals topic, in the order of its numbers.
     */
    void sealed(com.iamcesarcuellar.ledger.ledger.Seals.Seal seal) {
        outbox.append(
                EventCatalog.SEAL_CREATED,
                seal.organizationId(),
                seal.organizationId(),
                new com.iamcesarcuellar.ledger.ledger.events.SealCreated(
                        seal.number(),
                        seal.number() == 1 ? null : seal.number() - 1,
                        seal.formatVersion(),
                        seal.sealedAt(),
                        seal.sealedBy(),
                        com.iamcesarcuellar.ledger.common.ids.Actors.kindOf(seal.sealedBy())
                                .code(),
                        seal.entryCount(),
                        seal.lineCount(),
                        seal.firstEntryId(),
                        seal.lastEntryId(),
                        seal.totals().stream()
                                .map(total -> new com.iamcesarcuellar.ledger.ledger.events.SealCreated.Total(
                                        total.currency(), total.debits(), total.credits()))
                                .toList(),
                        seal.entriesSha256(),
                        seal.previousSha256(),
                        seal.sha256()));
    }

    /** A hold as it is after it was placed, captured or released. */
    void hold(Hold hold) {
        EventType type = switch (hold.status()) {
            case ACTIVE -> EventCatalog.HOLD_PLACED;
            case CAPTURED -> EventCatalog.HOLD_CAPTURED;
            case RELEASED -> EventCatalog.HOLD_RELEASED;
            case EXPIRED -> EventCatalog.HOLD_EXPIRED;
        };
        outbox.append(
                type,
                hold.organizationId(),
                hold.accountId(),
                new HoldChanged(
                        hold.id(),
                        hold.accountId(),
                        hold.status().code(),
                        hold.amount(),
                        hold.currency(),
                        hold.createdAt(),
                        hold.expiresAt(),
                        origin(hold.origin()),
                        hold.status() == HoldStatus.CAPTURED ? hold.capturedAmount() : 0,
                        hold.releasedAmount(),
                        hold.captureEntryId(),
                        hold.resolvedAt()));
    }

    /** A hold the worker expired: what it set aside is available again. */
    public void expired(
            UUID holdId,
            UUID organizationId,
            UUID accountId,
            long amount,
            String currency,
            Instant createdAt,
            Instant expiresAt,
            Origin origin,
            Instant expiredAt) {
        outbox.append(
                EventCatalog.HOLD_EXPIRED,
                organizationId,
                accountId,
                new HoldChanged(
                        holdId,
                        accountId,
                        HoldStatus.EXPIRED.code(),
                        amount,
                        currency,
                        createdAt,
                        expiresAt,
                        origin(origin),
                        0,
                        amount,
                        null,
                        expiredAt));
    }

    private static OriginRef origin(Origin origin) {
        return origin == null ? null : new OriginRef(origin.type(), origin.id());
    }
}
