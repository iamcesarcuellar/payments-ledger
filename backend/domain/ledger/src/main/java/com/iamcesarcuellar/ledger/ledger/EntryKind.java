package com.iamcesarcuellar.ledger.ledger;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Why an entry exists. Manual entries are recorded by a member; a reversal undoes another entry and is created only by
 * {@link Ledger#reverse}; a hold capture moves money that a hold set aside, comes from that hold and is created only by
 * {@link Holds#capture}. An incoming payment credits what the instant-payment rail settled and comes from that payment;
 * a payment return gives back, through the rail, a payment that could not be applied, or what a returned payment was
 * charged, and comes from that return. Each entry of those two kinds is the only one of its kind from its origin.
 *
 * <p>The five payout kinds are the steps of a payout by bank batch, each from that payout (ADR 60): its request takes
 * the money out of the wallet into payouts in transit; its cancellation, before any batch, or the bank's rejection
 * gives it back to the wallet (or to payouts to return to holders when the wallet no longer takes entries); the bank's
 * payment settles it into the payout bank; and the bank's return after paying gives it back from the payout bank. A
 * payout has at most one entry of each kind.
 *
 * <p>A reconciliation adjustment settles a difference reconciliation found between the rail's clearing account and the
 * rail's settlement file; it comes from the approved resolution of that difference, one entry per resolution (ADR 94).
 */
public enum EntryKind {
    MANUAL,
    REVERSAL,
    HOLD_CAPTURE,
    INCOMING_PAYMENT,
    PAYMENT_RETURN,
    PAYOUT_REQUEST,
    PAYOUT_CANCELLATION,
    PAYOUT_SETTLEMENT,
    PAYOUT_REJECTION,
    PAYOUT_RETURN,
    RECONCILIATION_ADJUSTMENT;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static EntryKind fromCode(String code) {
        return Codes.parse(EntryKind.class, code);
    }

    /** The type of origin an entry of this kind comes from, or null for the kinds that have none or a hold. */
    public String originType() {
        return switch (this) {
            case INCOMING_PAYMENT -> Origin.INCOMING_PAYMENT;
            case PAYMENT_RETURN -> Origin.PAYMENT_RETURN;
            case PAYOUT_REQUEST, PAYOUT_CANCELLATION, PAYOUT_SETTLEMENT, PAYOUT_REJECTION, PAYOUT_RETURN ->
                Origin.PAYOUT;
            case RECONCILIATION_ADJUSTMENT -> Origin.RECONCILIATION_RESOLUTION;
            case MANUAL, REVERSAL, HOLD_CAPTURE -> null;
        };
    }

    /** Whether an operation records entries of this kind, so that only that operation undoes them (ADR 57). */
    public boolean isFromOperation() {
        return originType() != null;
    }
}
