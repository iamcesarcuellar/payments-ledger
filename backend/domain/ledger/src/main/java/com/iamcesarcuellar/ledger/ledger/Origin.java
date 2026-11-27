package com.iamcesarcuellar.ledger.ledger;

import java.util.UUID;

/**
 * The operation an entry or a hold comes from, such as a payment or a payout: its type in lowercase words joined by
 * underscores, and its identifier in the module that owns it. Manual entries, reversals and holds placed by hand have
 * none; the entry that captures a hold comes from that hold. Entries of the kinds incoming_payment and payment_return
 * come from an origin of the same type, and the five payout kinds from a payout (see {@link EntryKind#originType()}).
 */
public record Origin(String type, UUID id) {

    /** The type of origin of the entry that captures a hold, whose identifier is the hold's. */
    public static final String HOLD = "hold";
    /** An incoming payment of the instant-payment rail: the origin of the entry that credits it. */
    public static final String INCOMING_PAYMENT = "incoming_payment";
    /** The return of an incoming payment: the origin of its hold, or of the entry that gives the money back. */
    public static final String PAYMENT_RETURN = "payment_return";
    /** The refund of part or all of an incoming payment: the origin of the hold that sets its money apart. */
    public static final String PAYMENT_REFUND = "payment_refund";
    /** A payout by bank batch: the origin of the entry of each of its steps. */
    public static final String PAYOUT = "payout";
    /** The approved resolution of a reconciliation difference: the origin of its adjusting entry. */
    public static final String RECONCILIATION_RESOLUTION = "reconciliation_resolution";

    public static Origin hold(UUID holdId) {
        return new Origin(HOLD, holdId);
    }
}
