package com.iamcesarcuellar.ledger.reconciliation.internal;

import com.iamcesarcuellar.ledger.common.events.ConsumedEvent;
import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.ledger.events.MovementRecorded;
import com.iamcesarcuellar.ledger.payments.RailReferences;
import com.iamcesarcuellar.ledger.reconciliation.internal.LedgerLineRepository.LedgerLine;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * The ledger's side of reconciliation as its consumer writes it (ADR 91): a second consumer of the movements topic, with
 * a group of its own, keeps once each line of an organization's rail clearing account (1100 in COP), with the rail's
 * reference of the operation its entry comes from (asked of payments' public entry point, never its tables). What it
 * keeps is a function of the set of events it has received: a line is keyed by its entry and number, and nothing is
 * matched here; the worker's reconciliation does that, once the copy is complete up to the instant it matches.
 */
@Component
public class LedgerSide {

    /** The consumer that keeps the ledger's side, and the name of its group and its inbox. */
    public static final String CONSUMER = "reconciliation-movements";

    private final ClearingAccounts accounts;
    private final RailReferences references;
    private final LedgerLineRepository lines;
    private final JsonMapper mapper;
    private final Clock clock;

    public LedgerSide(
            ClearingAccounts accounts,
            RailReferences references,
            LedgerLineRepository lines,
            JsonMapper mapper,
            Clock clock) {
        this.accounts = accounts;
        this.references = references;
        this.lines = lines;
        this.mapper = mapper;
        this.clock = clock;
    }

    /** Whether the ledger's side is built from events of this type. */
    public boolean takes(String type) {
        return EventCatalog.MOVEMENT_RECORDED.name().equals(type);
    }

    /**
     * Keeps the movement in the caller's transaction, which also marks it in the inbox, when it is a line of the
     * organization's rail clearing account; true when it wrote it. A version this code does not know is refused, so that
     * the event waits in the retry topics and the failed topic until code that knows it runs.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean apply(ConsumedEvent event) {
        if (event.schemaVersion() != EventCatalog.MOVEMENT_RECORDED.version()) {
            throw new IllegalStateException(
                    "movement.recorded version " + event.schemaVersion() + " is not known here");
        }
        MovementRecorded movement = event.data(mapper, MovementRecorded.class);
        if (movement.entryId() == null
                || movement.accountId() == null
                || movement.side() == null
                || movement.entryKind() == null
                || movement.recordedAt() == null) {
            throw new IllegalArgumentException("Event " + event.id() + " is not a whole movement");
        }
        Optional<UUID> clearing = accounts.clearing(event.organizationId());
        if (clearing.isEmpty() || !clearing.get().equals(movement.accountId())) {
            return false;
        }
        String originType = movement.origin() == null ? null : movement.origin().type();
        UUID originId = movement.origin() == null ? null : movement.origin().id();
        String reference = LedgerLineRepository.ADJUSTMENT.equals(movement.entryKind())
                ? null
                : references.of(event.organizationId(), originType, originId).orElse(null);
        return lines.insert(
                new LedgerLine(
                        movement.entryId(),
                        movement.lineNumber(),
                        event.organizationId(),
                        movement.accountId(),
                        movement.side(),
                        movement.amount(),
                        movement.recordedAt(),
                        movement.entryKind(),
                        originType,
                        originId,
                        movement.reverses(),
                        reference),
                event.id(),
                clock.instant());
    }
}
