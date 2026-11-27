package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.SystemAccounts;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.ledger.Entry;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Hold;
import com.iamcesarcuellar.ledger.ledger.HoldCapture;
import com.iamcesarcuellar.ledger.ledger.HoldDestination;
import com.iamcesarcuellar.ledger.ledger.Holds;
import com.iamcesarcuellar.ledger.ledger.Ledger;
import com.iamcesarcuellar.ledger.ledger.NewEntry;
import com.iamcesarcuellar.ledger.ledger.NewHold;
import com.iamcesarcuellar.ledger.ledger.NewLine;
import com.iamcesarcuellar.ledger.ledger.Origin;
import com.iamcesarcuellar.ledger.ledger.Side;
import com.iamcesarcuellar.ledger.payments.PaymentStatus;
import com.iamcesarcuellar.ledger.payments.PaymentsProblems;
import com.iamcesarcuellar.ledger.payments.ReturnReason;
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
 * Returns of incoming payments, whole and once (ADR 38), in three steps so that no transaction waits for the rail:
 *
 * <ol>
 *   <li>the return is written pending, after its money is set apart: a completed payment's amount in a hold on
 *       the wallet that lasts longer than any return takes (refused at once, with nothing sent, when the wallet no
 *       longer has it available); an unapplied payment's is in 2600 already;</li>
 *   <li>the return message goes to the rail, outside any transaction;</li>
 *   <li>the rail's answer resolves it: settled captures the hold into the rail's clearing account (or records an
 *       entry from 2600 to it) and the payment is returned; rejected releases the hold and the payment may be
 *       returned again; no answer leaves it pending, with the money apart, until the worker asks the rail.</li>
 * </ol>
 *
 * Locks follow ADR 44: the payment's row, then the return's, then the hold's and the balances, through the
 * ledger's entry points.
 */
@Service
public class PaymentReturnService {

    /** A return written pending, and what the rail needs to settle it. */
    public record PreparedReturn(PaymentReturn paymentReturn, String participantId, ReturnOrder order) {
    }

    private final PaymentRepository payments;
    private final ReturnRepository returns;
    private final ParticipantService participants;
    private final SystemAccounts systemAccounts;
    private final Holds holds;
    private final Ledger ledger;
    private final InstantPaymentRail rail;
    private final PaymentsMetrics metrics;
    private final PaymentsProperties properties;
    private final ObservationRegistry observations;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public PaymentReturnService(PaymentRepository payments, ReturnRepository returns, ParticipantService participants,
            SystemAccounts systemAccounts, Holds holds, Ledger ledger, InstantPaymentRail rail, PaymentsMetrics metrics,
            PaymentsProperties properties, ObservationRegistry observations, PlatformTransactionManager transactionManager,
            Clock clock) {
        this.payments = payments;
        this.returns = returns;
        this.participants = participants;
        this.systemAccounts = systemAccounts;
        this.holds = holds;
        this.ledger = ledger;
        this.rail = rail;
        this.metrics = metrics;
        this.properties = properties;
        this.observations = observations;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * Step 1: writes the return pending, or finds the one a retry of the same request wrote. Refused when the
     * payment is not completed or unapplied, is returned already, has another return pending, or when the wallet
     * no longer has the amount available.
     */
    public PreparedReturn prepare(ActiveOrganization active, UUID paymentId, ReturnReason reason, String requestKey) {
        active.require(Permission.PAYMENTS_RETURN);
        UUID organizationId = active.organizationId();
        return transactions.execute(status -> {
            IncomingPayment payment = payments.lock(organizationId, paymentId).orElseThrow(PaymentsProblems::paymentNotFound);
            if (payment.status() == PaymentStatus.RETURNED) {
                throw PaymentsProblems.paymentAlreadyReturned(paymentId);
            }
            Optional<PaymentReturn> live = returns.live(paymentId);
            if (live.isPresent()) {
                if (requestKey != null && requestKey.equals(live.get().requestKey())) {
                    return prepared(payment, live.get());
                }
                throw PaymentsProblems.paymentReturnInProgress(paymentId, live.get().id());
            }
            if (payment.status() != PaymentStatus.COMPLETED && payment.status() != PaymentStatus.UNAPPLIED) {
                throw PaymentsProblems.paymentNotReturnable(paymentId, payment.status());
            }
            Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
            UUID returnId = Ids.newId(now);
            UUID holdId = null;
            if (payment.status() == PaymentStatus.COMPLETED) {
                Hold hold = holds.place(new NewHold(organizationId, payment.accountId(), payment.amount(), "COP",
                        properties.returnHold(), "Return of the incoming payment from " + shorten(payment.debtorName()),
                        active.userId(), new Origin(Origin.PAYMENT_RETURN, returnId)));
                holdId = hold.id();
            }
            PaymentReturn created = new PaymentReturn(returnId, organizationId, paymentId, payment.status(), payment.amount(),
                    "COP", reason, ReturnStatus.PENDING, null, messageId(), requestKey, active.userId(), now, null, holdId, null);
            returns.insert(created);
            metrics.returnRequested();
            return prepared(payment, created);
        });
    }

    /** Step 2: the rail settles the return or rejects it; no answer leaves it pending. No transaction is open. */
    public RailAnswer send(PreparedReturn prepared) {
        return Observation.createNotStarted("ledger.payments.return.send", observations)
                .contextualName("send payment return")
                .observe(() -> rail.sendReturn(prepared.participantId(), prepared.order()));
    }

    /** Step 3, in the caller's transaction: applies the rail's answer to a pending return; anything else changes nothing. */
    @Transactional
    public void resolve(UUID organizationId, UUID returnId, RailAnswer answer) {
        if (!answer.isFinal()) {
            return;
        }
        // Which payment it returns never changes, so it is read without a lock; then the payment's row is locked
        // before the return's (ADR 44).
        PaymentReturn found = returns.find(returnId).orElseThrow();
        IncomingPayment payment = payments.lock(organizationId, found.paymentId()).orElseThrow();
        PaymentReturn pending = returns.lock(returnId).orElseThrow();
        if (pending.status() != ReturnStatus.PENDING) {
            return;
        }
        Instant now = after(pending.requestedAt());
        if (answer.outcome() == RailAnswer.Outcome.SETTLED) {
            UUID clearing = systemAccount(organizationId, AccountPurpose.RAIL_CLEARING);
            UUID entryId;
            if (pending.holdId() != null) {
                Hold captured = holds.capture(new HoldCapture(organizationId, pending.holdId(), null,
                        List.of(new HoldDestination(clearing, pending.amount())),
                        "Incoming payment returned to " + shorten(payment.debtorName()), Actors.SYSTEM));
                entryId = captured.captureEntryId();
            } else {
                UUID toReturn = systemAccount(organizationId, AccountPurpose.INCOMING_PAYMENTS_TO_RETURN);
                Entry entry = ledger.record(new NewEntry(organizationId, EntryKind.PAYMENT_RETURN,
                        "Incoming payment returned to " + shorten(payment.debtorName()) + ": the wallet was closed",
                        Actors.SYSTEM, new Origin(Origin.PAYMENT_RETURN, pending.id()),
                        List.of(new NewLine(toReturn, Side.DEBIT, pending.amount(), "COP"),
                                new NewLine(clearing, Side.CREDIT, pending.amount(), "COP"))));
                entryId = entry.id();
            }
            returns.completed(pending.id(), entryId, now);
            payments.returned(payment.id(), now);
            metrics.returnResolved(ReturnStatus.COMPLETED);
        } else {
            if (pending.holdId() != null) {
                holds.release(organizationId, pending.holdId(), Actors.SYSTEM);
            }
            returns.rejected(pending.id(), answer.reason() == null ? StatusReason.MS03 : answer.reason(), now);
            metrics.returnResolved(ReturnStatus.REJECTED);
        }
    }

    /** The return message, the same every time it is sent for this return. */
    public PreparedReturn prepared(IncomingPayment payment, PaymentReturn paymentReturn) {
        String participantId = participants.participantOf(payment.organizationId()).orElseThrow();
        ReturnOrder order = new ReturnOrder(paymentReturn.railMessageId(), paymentReturn.id().toString().replace("-", ""),
                payment.railTransactionId(), payment.railMessageId(), payment.endToEndId(), paymentReturn.amount(),
                paymentReturn.currency(), paymentReturn.reason().code());
        return new PreparedReturn(paymentReturn, participantId, order);
    }

    private UUID systemAccount(UUID organizationId, AccountPurpose purpose) {
        return systemAccounts.posting(organizationId, purpose, "COP")
                .orElseThrow(() -> new IllegalStateException("The chart has no " + purpose.code() + " account in COP"));
    }

    private Instant after(Instant earlier) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        return now.isBefore(earlier) ? earlier : now;
    }

    private static String messageId() {
        return Ids.newId().toString().replace("-", "");
    }

    private static String shorten(String name) {
        String text = name == null || name.isBlank() ? "an unnamed payer" : name.strip();
        return text.length() > 120 ? text.substring(0, 120).strip() : text;
    }
}
