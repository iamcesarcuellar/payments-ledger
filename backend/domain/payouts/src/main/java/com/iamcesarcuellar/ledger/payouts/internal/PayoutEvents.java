package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.EventCatalog.EventType;
import com.iamcesarcuellar.ledger.common.events.Outbox;
import com.iamcesarcuellar.ledger.payouts.BankReason;
import com.iamcesarcuellar.ledger.payouts.CreditedTo;
import com.iamcesarcuellar.ledger.payouts.PayoutStatus;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The events of payouts (ADR 71): one for each step, written through the outbox in the transaction of the step, after
 * the payout's row is locked (a request writes a new row after its entry): so the steps of one payout come out in order.
 * Their key is the account of the payout's wallet. Bodies carry identifiers, statuses, the bank's reason and amounts in
 * minor units: never the holder's name, document or bank account number (the destination is named by its identifier).
 */
@Component
public class PayoutEvents {

    /**
     * The body of the seven events of a payout, version 1. {@code entryId} is the entry of this step, when the step moves
     * money; {@code reason} the bank's, on a rejection or a return; {@code creditedTo} where the money went back.
     */
    public record PayoutChanged(
            UUID payoutId,
            UUID walletId,
            UUID accountId,
            UUID destinationId,
            String status,
            long amount,
            String currency,
            UUID batchId,
            Integer batchPosition,
            String reason,
            String creditedTo,
            UUID entryId) {}

    private final Outbox outbox;

    public PayoutEvents(Outbox outbox) {
        this.outbox = outbox;
    }

    /** The payout as it is after this step. */
    void changed(
            Payout payout,
            PayoutStatus status,
            UUID batchId,
            Integer batchPosition,
            BankReason reason,
            CreditedTo creditedTo,
            UUID entryId) {
        EventType type = switch (status) {
            case REQUESTED -> EventCatalog.PAYOUT_REQUESTED;
            case CANCELLED -> EventCatalog.PAYOUT_CANCELLED;
            case BATCHED -> EventCatalog.PAYOUT_BATCHED;
            case SENT -> EventCatalog.PAYOUT_SENT;
            case PAID -> EventCatalog.PAYOUT_PAID;
            case REJECTED -> EventCatalog.PAYOUT_REJECTED;
            case RETURNED -> EventCatalog.PAYOUT_RETURNED;
        };
        outbox.append(
                type,
                payout.organizationId(),
                payout.accountId(),
                new PayoutChanged(
                        payout.id(),
                        payout.walletId(),
                        payout.accountId(),
                        payout.destinationId(),
                        status.code(),
                        payout.amount(),
                        payout.currency(),
                        batchId,
                        batchPosition,
                        reason == null ? null : reason.code(),
                        creditedTo == null ? null : creditedTo.code(),
                        entryId));
    }
}
