package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.EventCatalog.EventType;
import com.iamcesarcuellar.ledger.common.events.Outbox;
import com.iamcesarcuellar.ledger.payments.PaymentStatus;
import com.iamcesarcuellar.ledger.payments.RefundStatus;
import com.iamcesarcuellar.ledger.payments.ReturnStatus;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The events of payments, their returns and refunds (ADR 71), written through the outbox in the transaction of each
 * step, after the payment's row is locked: so the steps of one payment come out in order. Their key is the account of
 * the payment's wallet; a payment rejected before any wallet was found has none, and is keyed by its own identifier.
 * Bodies carry identifiers, statuses, reasons and amounts in minor units: never the payer's name or account, the key's
 * value or the payment's reference.
 */
@Component
public class PaymentEvents {

    /**
     * The body of the six events of a payment, version 1. {@code amount} and {@code currency} are as the rail sent them
     * (a rejected order may lack them); {@code netAmount} and {@code chargesAmount} are those of a payment credited to a
     * wallet, {@code entryId} the entry that credited it, {@code returnId} the return that gave it back.
     */
    public record PaymentChanged(
            UUID paymentId,
            UUID walletId,
            UUID accountId,
            String status,
            String reason,
            Long amount,
            String currency,
            String railTransactionId,
            UUID entryId,
            Long netAmount,
            Long chargesAmount,
            Instant availableAt,
            UUID releaseHoldId,
            UUID returnId) {}

    /** The body of the three events of a payment's return, version 1. */
    public record ReturnChanged(
            UUID returnId,
            UUID paymentId,
            UUID walletId,
            UUID accountId,
            String status,
            String reason,
            String rejectionReason,
            long amount,
            String currency,
            long chargesAmount,
            UUID holdId,
            UUID entryId,
            UUID chargesEntryId) {}

    /** The body of the three events of a refund, version 1. */
    public record RefundChanged(
            UUID refundId,
            UUID paymentId,
            UUID walletId,
            UUID accountId,
            String status,
            String reason,
            String rejectionReason,
            long amount,
            String currency,
            UUID holdId,
            UUID entryId) {}

    private final Outbox outbox;

    public PaymentEvents(Outbox outbox) {
        this.outbox = outbox;
    }

    /** Accepted, or rejected with its reason, in the transaction that received it. */
    void decided(IncomingPayment payment, StatusReason rejection) {
        PaymentStatus status = rejection == null ? PaymentStatus.ACCEPTED : PaymentStatus.REJECTED;
        payment(
                rejection == null ? EventCatalog.PAYMENT_ACCEPTED : EventCatalog.PAYMENT_REJECTED,
                payment,
                status,
                rejection,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    /** Completed (credited to the wallet, with what it was charged) or unapplied (into 2600), with its entry. */
    void settled(
            IncomingPayment payment,
            PaymentStatus status,
            UUID entryId,
            Long net,
            Instant availableAt,
            UUID releaseHoldId) {
        Long charges = net == null || payment.amount() == null ? null : payment.amount() - net;
        payment(
                status == PaymentStatus.COMPLETED ? EventCatalog.PAYMENT_COMPLETED : EventCatalog.PAYMENT_UNAPPLIED,
                payment,
                status,
                null,
                entryId,
                net,
                charges,
                availableAt,
                releaseHoldId,
                null);
    }

    void failed(IncomingPayment payment, StatusReason reason) {
        payment(
                EventCatalog.PAYMENT_FAILED,
                payment,
                PaymentStatus.FAILED,
                reason,
                payment.entryId(),
                null,
                null,
                null,
                null,
                null);
    }

    void returned(IncomingPayment payment, UUID returnId) {
        payment(
                EventCatalog.PAYMENT_RETURNED,
                payment,
                PaymentStatus.RETURNED,
                null,
                payment.entryId(),
                null,
                null,
                null,
                payment.releaseHoldId(),
                returnId);
    }

    /** A return as it is after this step: requested (pending), completed or rejected. */
    void returnChanged(PaymentReturn paymentReturn, IncomingPayment payment) {
        EventType type = switch (paymentReturn.status()) {
            case PENDING -> EventCatalog.PAYMENT_RETURN_REQUESTED;
            case COMPLETED -> EventCatalog.PAYMENT_RETURN_COMPLETED;
            case REJECTED -> EventCatalog.PAYMENT_RETURN_REJECTED;
        };
        outbox.append(
                type,
                payment.organizationId(),
                key(payment),
                new ReturnChanged(
                        paymentReturn.id(),
                        payment.id(),
                        payment.walletId(),
                        payment.accountId(),
                        paymentReturn.status().code(),
                        paymentReturn.reason().code(),
                        paymentReturn.rejectionReason() == null
                                ? null
                                : paymentReturn.rejectionReason().code(),
                        paymentReturn.amount(),
                        paymentReturn.currency(),
                        paymentReturn.chargesAmount(),
                        paymentReturn.holdId(),
                        paymentReturn.entryId(),
                        paymentReturn.chargesEntryId()));
    }

    /** A refund as it is after this step: requested (pending), completed or rejected. */
    void refundChanged(PaymentRefund refund, IncomingPayment payment) {
        EventType type = switch (refund.status()) {
            case PENDING -> EventCatalog.REFUND_REQUESTED;
            case COMPLETED -> EventCatalog.REFUND_COMPLETED;
            case REJECTED -> EventCatalog.REFUND_REJECTED;
        };
        outbox.append(
                type,
                payment.organizationId(),
                key(payment),
                new RefundChanged(
                        refund.id(),
                        payment.id(),
                        payment.walletId(),
                        payment.accountId(),
                        refund.status().code(),
                        refund.reason().code(),
                        refund.rejectionReason() == null
                                ? null
                                : refund.rejectionReason().code(),
                        refund.amount(),
                        refund.currency(),
                        refund.holdId(),
                        refund.entryId()));
    }

    /** The return as it ended: completed with its entries, or rejected with the rail's reason. */
    static PaymentReturn resolved(
            PaymentReturn pending,
            ReturnStatus status,
            StatusReason rejection,
            UUID entryId,
            UUID chargesEntryId,
            Instant at) {
        return new PaymentReturn(
                pending.id(),
                pending.organizationId(),
                pending.paymentId(),
                pending.fromStatus(),
                pending.amount(),
                pending.currency(),
                pending.reason(),
                status,
                rejection,
                pending.railMessageId(),
                pending.requestKey(),
                pending.requestedBy(),
                pending.requestedAt(),
                at,
                pending.holdId(),
                entryId,
                pending.chargesAmount(),
                chargesEntryId);
    }

    /** The refund as it ended: completed with its entry, or rejected with the rail's reason. */
    static PaymentRefund resolved(
            PaymentRefund pending, RefundStatus status, StatusReason rejection, UUID entryId, Instant at) {
        return new PaymentRefund(
                pending.id(),
                pending.organizationId(),
                pending.paymentId(),
                pending.amount(),
                pending.currency(),
                pending.reason(),
                status,
                rejection,
                pending.railMessageId(),
                pending.requestKey(),
                pending.requestedBy(),
                pending.requestedAt(),
                at,
                pending.holdId(),
                entryId);
    }

    private void payment(
            EventType type,
            IncomingPayment payment,
            PaymentStatus status,
            StatusReason reason,
            UUID entryId,
            Long net,
            Long charges,
            Instant availableAt,
            UUID releaseHoldId,
            UUID returnId) {
        outbox.append(
                type,
                payment.organizationId(),
                key(payment),
                new PaymentChanged(
                        payment.id(),
                        payment.walletId(),
                        payment.accountId(),
                        status.code(),
                        reason == null ? null : reason.code(),
                        payment.amount(),
                        payment.currency(),
                        payment.railTransactionId(),
                        entryId,
                        net,
                        charges,
                        availableAt,
                        releaseHoldId,
                        returnId));
    }

    /** The account of the payment's wallet; the payment itself when it reached none. */
    private static UUID key(IncomingPayment payment) {
        return payment.accountId() != null ? payment.accountId() : payment.id();
    }
}
