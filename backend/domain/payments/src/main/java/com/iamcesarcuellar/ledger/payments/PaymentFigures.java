package com.iamcesarcuellar.ledger.payments;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * How other modules read what payments, returns and refunds amounted to, without reading payments' tables (ADR 105): a
 * merchant's settlement adds them up next to the wallet's lines in the ledger. Amounts are integers of the minor unit;
 * nothing here names a payer or carries a document. It reads in the caller's transaction and locks nothing.
 */
public interface PaymentFigures {

    /**
     * Of each payment credited to a wallet: its amount, what it was charged (the fee, the VAT on the fee and the
     * withholdings, as they were written when it was credited) and the net the wallet kept.
     */
    Map<UUID, Credited> payments(UUID organizationId, Collection<UUID> paymentIds);

    /** Of each return: its payment, the amount the payer got back and the part of it that undid the charges. */
    Map<UUID, Returned> returns(UUID organizationId, Collection<UUID> returnIds);

    /** Of each refund: its payment and its amount. */
    Map<UUID, Refunded> refunds(UUID organizationId, Collection<UUID> refundIds);

    record Credited(
            UUID paymentId,
            String railTransactionId,
            long amount,
            long fee,
            long vat,
            long withholdings,
            long net,
            String currency,
            Instant creditedAt) {}

    record Returned(UUID returnId, UUID paymentId, long amount, long chargesAmount, String status) {}

    record Refunded(UUID refundId, UUID paymentId, long amount, String status) {}
}
