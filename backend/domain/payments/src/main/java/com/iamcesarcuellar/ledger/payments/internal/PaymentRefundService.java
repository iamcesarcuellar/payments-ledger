package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.SystemAccounts;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.ledger.Hold;
import com.iamcesarcuellar.ledger.ledger.HoldCapture;
import com.iamcesarcuellar.ledger.ledger.HoldDestination;
import com.iamcesarcuellar.ledger.ledger.Holds;
import com.iamcesarcuellar.ledger.ledger.NewHold;
import com.iamcesarcuellar.ledger.ledger.Origin;
import com.iamcesarcuellar.ledger.payments.PaymentStatus;
import com.iamcesarcuellar.ledger.payments.PaymentsProblems;
import com.iamcesarcuellar.ledger.payments.RefundReason;
import com.iamcesarcuellar.ledger.payments.RefundStatus;
import com.iamcesarcuellar.ledger.payments.ReturnStatus;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import com.iamcesarcuellar.ledger.payments.rail.InstantPaymentRail;
import com.iamcesarcuellar.ledger.payments.rail.RailAnswer;
import com.iamcesarcuellar.ledger.payments.rail.ReturnOrder;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Refunds of incoming payments (ADR 65): part or all of a completed payment goes back to its payer through the rail, as
 * a return of that amount, at the request of whoever received it. A payment may have several; what its refunds pending
 * and completed add up to never exceeds its amount, which the database also enforces. The payment's charges stay as
 * they were: the fee, its VAT and the withholdings are not undone, and the withholding summary keeps counting the
 * payment. Three steps, as a return's, so that no transaction waits for the rail:
 *
 * <ol>
 *   <li>the refund is written pending, with its money set apart by a hold on the wallet that comes from the refund and
 *       lasts longer than any refund takes; it is taken from what the wallet has available, so money the release
 *       schedule still keeps apart is not used (the schedule's hold is left as it is), and a wallet without the amount
 *       available is refused with nothing sent;</li>
 *   <li>the return message goes to the rail, outside any transaction;</li>
 *   <li>the rail's answer resolves it: settled captures the hold into the rail's clearing account (1100), rejected
 *       releases it; no answer leaves it pending until the worker asks the rail.</li>
 * </ol>
 *
 * A refund and a whole return never mix: a payment with a refund pending or completed is not returned, and a payment
 * returned, or with a return pending, is not refunded; an unapplied payment's money is in 2600 and goes back by a
 * return. Locks follow ADR 66: the payment's row, then the refund's, then the hold and the balances.
 */
@Service
public class PaymentRefundService {

    /** A refund written pending, and what the rail needs to settle it. */
    public record PreparedRefund(PaymentRefund refund, String participantId, ReturnOrder order) {}

    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final ReturnRepository returns;
    private final ParticipantService participants;
    private final SystemAccounts systemAccounts;
    private final Holds holds;
    private final InstantPaymentRail rail;
    private final PaymentsMetrics metrics;
    private final PaymentEvents events;
    private final PaymentsProperties properties;
    private final ObservationRegistry observations;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public PaymentRefundService(
            PaymentRepository payments,
            RefundRepository refunds,
            ReturnRepository returns,
            ParticipantService participants,
            SystemAccounts systemAccounts,
            Holds holds,
            InstantPaymentRail rail,
            PaymentsMetrics metrics,
            PaymentEvents events,
            PaymentsProperties properties,
            ObservationRegistry observations,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.payments = payments;
        this.refunds = refunds;
        this.returns = returns;
        this.participants = participants;
        this.systemAccounts = systemAccounts;
        this.holds = holds;
        this.rail = rail;
        this.metrics = metrics;
        this.events = events;
        this.properties = properties;
        this.observations = observations;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * Step 1: writes the refund pending, or finds the one a retry of the same request wrote. Refused when the payment
     * is not completed, was returned or has a return pending, or when its refunds would add up to more than its amount.
     */
    public PreparedRefund prepare(
            ActiveOrganization active, UUID paymentId, long amount, RefundReason reason, String requestKey) {
        active.require(Permission.PAYMENTS_REFUND);
        UUID organizationId = active.organizationId();
        return transactions.execute(status -> {
            IncomingPayment payment =
                    payments.lock(organizationId, paymentId).orElseThrow(PaymentsProblems::paymentNotFound);
            if (requestKey != null) {
                Optional<PaymentRefund> retried = refunds.byRequestKey(paymentId, requestKey);
                if (retried.isPresent()) {
                    return prepared(payment, retried.get());
                }
            }
            if (payment.status() == PaymentStatus.RETURNED) {
                throw PaymentsProblems.paymentNotRefundable(paymentId, PaymentsProblems.NotRefundable.RETURNED);
            }
            if (payment.status() != PaymentStatus.COMPLETED) {
                throw PaymentsProblems.paymentNotRefundable(paymentId, PaymentsProblems.NotRefundable.NOT_COMPLETED);
            }
            Optional<PaymentReturn> live = returns.live(paymentId);
            if (live.isPresent() && live.get().status() == ReturnStatus.PENDING) {
                throw PaymentsProblems.paymentNotRefundable(
                        paymentId, PaymentsProblems.NotRefundable.RETURN_IN_PROGRESS);
            }
            long refundable = payment.amount()
                    - refunds.totals(List.of(paymentId))
                            .getOrDefault(paymentId, RefundRepository.Totals.NONE)
                            .live();
            if (amount > refundable) {
                throw PaymentsProblems.refundExceedsPayment(paymentId, refundable);
            }
            Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
            UUID refundId = Ids.newId(now);
            Hold hold = holds.place(new NewHold(
                    organizationId,
                    payment.accountId(),
                    amount,
                    "COP",
                    properties.returnHold(),
                    "Refund of the incoming payment from " + shorten(payment.debtorName()),
                    active.actorId(),
                    new Origin(Origin.PAYMENT_REFUND, refundId)));
            PaymentRefund created = new PaymentRefund(
                    refundId,
                    organizationId,
                    paymentId,
                    amount,
                    "COP",
                    reason,
                    RefundStatus.PENDING,
                    null,
                    messageId(),
                    requestKey,
                    active.actorId(),
                    now,
                    null,
                    hold.id(),
                    null);
            refunds.insert(created);
            events.refundChanged(created, payment);
            metrics.refundRequested();
            return prepared(payment, created);
        });
    }

    /** Step 2: the rail settles the refund or rejects it; no answer leaves it pending. No transaction is open. */
    public RailAnswer send(PreparedRefund prepared) {
        return Observation.createNotStarted("ledger.payments.refund.send", observations)
                .contextualName("send payment refund")
                .observe(() -> rail.sendReturn(prepared.participantId(), prepared.order()));
    }

    /** Step 3, in the caller's transaction: applies the rail's answer to a pending refund; anything else changes nothing. */
    @Transactional
    public void resolve(UUID organizationId, UUID refundId, RailAnswer answer) {
        if (!answer.isFinal()) {
            return;
        }
        // Which payment it refunds never changes, so it is read without a lock; then the payment's row is locked before
        // the refund's (ADR 66).
        PaymentRefund found = refunds.find(refundId).orElseThrow();
        IncomingPayment payment =
                payments.lock(organizationId, found.paymentId()).orElseThrow();
        PaymentRefund pending = refunds.lock(refundId).orElseThrow();
        if (pending.status() != RefundStatus.PENDING) {
            return;
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        if (now.isBefore(pending.requestedAt())) {
            now = pending.requestedAt();
        }
        if (answer.outcome() == RailAnswer.Outcome.SETTLED) {
            UUID clearing = systemAccounts
                    .posting(organizationId, AccountPurpose.RAIL_CLEARING, "COP")
                    .orElseThrow(() -> new IllegalStateException("The chart has no rail clearing account in COP"));
            Hold captured = holds.capture(new HoldCapture(
                    organizationId,
                    pending.holdId(),
                    null,
                    List.of(new HoldDestination(clearing, pending.amount())),
                    "Incoming payment refunded to " + shorten(payment.debtorName()),
                    Actors.SYSTEM));
            refunds.completed(pending.id(), captured.captureEntryId(), now);
            events.refundChanged(
                    PaymentEvents.resolved(pending, RefundStatus.COMPLETED, null, captured.captureEntryId(), now),
                    payment);
            metrics.refundResolved(RefundStatus.COMPLETED);
        } else {
            holds.release(organizationId, pending.holdId(), Actors.SYSTEM);
            StatusReason reason = answer.reason() == null ? StatusReason.MS03 : answer.reason();
            refunds.rejected(pending.id(), reason, now);
            events.refundChanged(PaymentEvents.resolved(pending, RefundStatus.REJECTED, reason, null, now), payment);
            metrics.refundResolved(RefundStatus.REJECTED);
        }
    }

    @Transactional(readOnly = true)
    public List<PaymentRefund> list(ActiveOrganization active, UUID paymentId) {
        active.require(Permission.PAYMENTS_VIEW);
        var _ = payments.find(active.organizationId(), paymentId).orElseThrow(PaymentsProblems::paymentNotFound);
        return refunds.ofPayment(paymentId);
    }

    /** One refund of the payment as it stands now, for whoever has already checked the caller's permission. */
    @Transactional(readOnly = true)
    public PaymentRefund detail(UUID organizationId, UUID paymentId, UUID refundId) {
        var _ = payments.find(organizationId, paymentId).orElseThrow(PaymentsProblems::paymentNotFound);
        return refunds.find(refundId)
                .filter(refund -> refund.paymentId().equals(paymentId))
                .orElseThrow(PaymentsProblems::refundNotFound);
    }

    /**
     * The refund's message to the rail: a return of the refund's amount of the payment's transfer, with the refund's
     * reason as the return's proprietary reason; the same every time it is sent for this refund.
     */
    public PreparedRefund prepared(IncomingPayment payment, PaymentRefund refund) {
        String participantId =
                participants.participantOf(payment.organizationId()).orElseThrow();
        ReturnOrder order = new ReturnOrder(
                refund.railMessageId(),
                refund.id().toString().replace("-", ""),
                payment.railTransactionId(),
                payment.railMessageId(),
                payment.endToEndId(),
                refund.amount(),
                refund.currency(),
                refund.reason().code());
        return new PreparedRefund(refund, participantId, order);
    }

    private static String messageId() {
        return Ids.newId().toString().replace("-", "");
    }

    private static String shorten(String name) {
        String text = name == null || name.isBlank() ? "an unnamed payer" : name.strip();
        return text.length() > 120 ? text.substring(0, 120).strip() : text;
    }
}
