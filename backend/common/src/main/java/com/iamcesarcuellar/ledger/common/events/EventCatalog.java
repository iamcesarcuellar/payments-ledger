package com.iamcesarcuellar.ledger.common.events;

import java.util.List;
import java.util.Optional;

/**
 * The catalogue of events (ADR 71): one topic per kind of fact, each with a name and a version, and every type of event
 * with its own name, the version of its schema and its topic. The schemas and the document that describes each type
 * are in docs/events. A change a reader of the old schema would not understand is a new version, never an edit.
 *
 * <p>Keys are accounts: a movement and a hold by the account they touch; a payment, its return, a refund and a payout by
 * the account of their wallet; the facts of reconciliation (files, differences, adjustments) by the organization's rail
 * clearing account. There are two exceptions: a seal of the ledger, keyed by its organization, whose whole chain it
 * follows (ADR 108); and a payment rejected before any wallet was found, which has no account and is keyed by its own
 * identifier. The order of the events of one key is kept within its topic (ADR 71, 74, 98).
 */
public final class EventCatalog {

    /** A topic of facts: its name ends in its version, and its events never expire (ADR 78). */
    public record Topic(String name, int partitions) {}

    /** A type of event: its name, the version of its schema, its topic, and whether webhooks may subscribe to it. */
    public record EventType(String name, int version, Topic topic, boolean offeredToWebhooks) {}

    public static final Topic MOVEMENTS = new Topic("ledger.movements.v1", 6);
    public static final Topic HOLDS = new Topic("ledger.holds.v1", 6);
    public static final Topic PAYMENTS = new Topic("ledger.payments.v1", 6);
    public static final Topic PAYOUTS = new Topic("ledger.payouts.v1", 6);
    public static final Topic RECONCILIATION = new Topic("ledger.reconciliation.v1", 6);
    /** The seals of each organization's ledger, keyed by the organization (ADR 108). */
    public static final Topic SEALS = new Topic("ledger.seals.v1", 3);

    public static final List<Topic> TOPICS = List.of(MOVEMENTS, HOLDS, PAYMENTS, PAYOUTS, RECONCILIATION, SEALS);

    public static final EventType MOVEMENT_RECORDED = new EventType("movement.recorded", 1, MOVEMENTS, false);

    public static final EventType HOLD_PLACED = new EventType("hold.placed", 1, HOLDS, false);
    public static final EventType HOLD_CAPTURED = new EventType("hold.captured", 1, HOLDS, false);
    public static final EventType HOLD_RELEASED = new EventType("hold.released", 1, HOLDS, false);
    public static final EventType HOLD_EXPIRED = new EventType("hold.expired", 1, HOLDS, false);

    public static final EventType PAYMENT_ACCEPTED = new EventType("payment.accepted", 1, PAYMENTS, true);
    public static final EventType PAYMENT_REJECTED = new EventType("payment.rejected", 1, PAYMENTS, true);
    public static final EventType PAYMENT_COMPLETED = new EventType("payment.completed", 1, PAYMENTS, true);
    public static final EventType PAYMENT_UNAPPLIED = new EventType("payment.unapplied", 1, PAYMENTS, true);
    public static final EventType PAYMENT_FAILED = new EventType("payment.failed", 1, PAYMENTS, true);
    public static final EventType PAYMENT_RETURNED = new EventType("payment.returned", 1, PAYMENTS, true);
    public static final EventType PAYMENT_RETURN_REQUESTED =
            new EventType("payment_return.requested", 1, PAYMENTS, true);
    public static final EventType PAYMENT_RETURN_COMPLETED =
            new EventType("payment_return.completed", 1, PAYMENTS, true);
    public static final EventType PAYMENT_RETURN_REJECTED = new EventType("payment_return.rejected", 1, PAYMENTS, true);
    public static final EventType REFUND_REQUESTED = new EventType("refund.requested", 1, PAYMENTS, true);
    public static final EventType REFUND_COMPLETED = new EventType("refund.completed", 1, PAYMENTS, true);
    public static final EventType REFUND_REJECTED = new EventType("refund.rejected", 1, PAYMENTS, true);

    public static final EventType PAYOUT_REQUESTED = new EventType("payout.requested", 1, PAYOUTS, true);
    public static final EventType PAYOUT_CANCELLED = new EventType("payout.cancelled", 1, PAYOUTS, true);
    public static final EventType PAYOUT_BATCHED = new EventType("payout.batched", 1, PAYOUTS, true);
    public static final EventType PAYOUT_SENT = new EventType("payout.sent", 1, PAYOUTS, true);
    public static final EventType PAYOUT_PAID = new EventType("payout.paid", 1, PAYOUTS, true);
    public static final EventType PAYOUT_REJECTED = new EventType("payout.rejected", 1, PAYOUTS, true);
    public static final EventType PAYOUT_RETURNED = new EventType("payout.returned", 1, PAYOUTS, true);

    public static final EventType SETTLEMENT_FILE_RECEIVED =
            new EventType("settlement_file.received", 1, RECONCILIATION, true);
    public static final EventType SETTLEMENT_FILE_REJECTED =
            new EventType("settlement_file.rejected", 1, RECONCILIATION, true);
    public static final EventType SETTLEMENT_FILE_RECONCILED =
            new EventType("settlement_file.reconciled", 1, RECONCILIATION, true);
    public static final EventType DIFFERENCE_OPENED =
            new EventType("reconciliation_difference.opened", 1, RECONCILIATION, true);
    public static final EventType DIFFERENCE_CLOSED =
            new EventType("reconciliation_difference.closed", 1, RECONCILIATION, true);
    public static final EventType ADJUSTMENT_PROPOSED =
            new EventType("reconciliation_adjustment.proposed", 1, RECONCILIATION, true);
    public static final EventType ADJUSTMENT_APPROVED =
            new EventType("reconciliation_adjustment.approved", 1, RECONCILIATION, true);
    public static final EventType ADJUSTMENT_REJECTED =
            new EventType("reconciliation_adjustment.rejected", 1, RECONCILIATION, true);
    public static final EventType ADJUSTMENT_WITHDRAWN =
            new EventType("reconciliation_adjustment.withdrawn", 1, RECONCILIATION, true);

    public static final EventType SEAL_CREATED = new EventType("seal.created", 1, SEALS, false);

    public static final List<EventType> TYPES = List.of(
            MOVEMENT_RECORDED,
            HOLD_PLACED,
            HOLD_CAPTURED,
            HOLD_RELEASED,
            HOLD_EXPIRED,
            PAYMENT_ACCEPTED,
            PAYMENT_REJECTED,
            PAYMENT_COMPLETED,
            PAYMENT_UNAPPLIED,
            PAYMENT_FAILED,
            PAYMENT_RETURNED,
            PAYMENT_RETURN_REQUESTED,
            PAYMENT_RETURN_COMPLETED,
            PAYMENT_RETURN_REJECTED,
            REFUND_REQUESTED,
            REFUND_COMPLETED,
            REFUND_REJECTED,
            PAYOUT_REQUESTED,
            PAYOUT_CANCELLED,
            PAYOUT_BATCHED,
            PAYOUT_SENT,
            PAYOUT_PAID,
            PAYOUT_REJECTED,
            PAYOUT_RETURNED,
            SETTLEMENT_FILE_RECEIVED,
            SETTLEMENT_FILE_REJECTED,
            SETTLEMENT_FILE_RECONCILED,
            DIFFERENCE_OPENED,
            DIFFERENCE_CLOSED,
            ADJUSTMENT_PROPOSED,
            ADJUSTMENT_APPROVED,
            ADJUSTMENT_REJECTED,
            ADJUSTMENT_WITHDRAWN,
            SEAL_CREATED);

    private EventCatalog() {}

    /** The type of that name, in its current version. */
    public static Optional<EventType> find(String name) {
        return TYPES.stream().filter(type -> type.name().equals(name)).findFirst();
    }

    /**
     * The types webhooks may subscribe to: payments, their returns, refunds, payouts and reconciliation; never movements
     * or holds.
     */
    public static List<EventType> offeredToWebhooks() {
        return TYPES.stream().filter(EventType::offeredToWebhooks).toList();
    }

    /** The topic of that name. */
    public static Optional<Topic> topic(String name) {
        return TOPICS.stream().filter(topic -> topic.name().equals(name)).findFirst();
    }
}
