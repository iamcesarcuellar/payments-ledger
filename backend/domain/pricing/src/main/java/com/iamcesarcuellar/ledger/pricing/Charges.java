package com.iamcesarcuellar.ledger.pricing;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The entry point of pricing for the module that credits incoming payments. Like the ledger's entry points, it works
 * inside the caller's transaction, which must exist, so that the charges, the payment's entry and the payment's own
 * rows commit or roll back together. Pricing knows nothing of payments: a payment is its identifier.
 *
 * <p>Locks (ADR 49, 58): pricing a merchant's payment takes the organization's price lock in shared mode before it
 * reads any price, so that no price changes between the reading and the commit; undoing locks the payment's charges.
 * Both come after the caller's payment and return rows, and before any hold or balance.
 */
public interface Charges {

    /**
     * Computes what the payment pays with the prices in effect now (the fee of the rail, the merchant's exception
     * replacing the organization's default, the VAT on the fee, the withholding rules that are on, and the release
     * delay), writes it for good and returns it. Customers' payments pay nothing and have no release delay; their
     * record says so. A payment is charged once: a second call for the same payment fails.
     */
    ChargeSet charge(PaymentToCharge payment);

    /**
     * Marks the payment's charges undone by {@code undoneBy} (a completed return) and returns them as they were
     * charged: the caller gives the money back. Charges are undone once.
     */
    ChargeSet undo(UUID organizationId, UUID paymentId, UUID undoneBy);

    /** The charges of a payment, if it was credited to a wallet since charges exist. */
    Optional<ChargeSet> find(UUID organizationId, UUID paymentId);

    /** The charges of each of these payments that has them. */
    Map<UUID, ChargeSet> find(UUID organizationId, Collection<UUID> paymentIds);
}
