package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.SystemAccounts;
import com.iamcesarcuellar.ledger.accounts.WalletDirectory;
import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.ledger.Entry;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Ledger;
import com.iamcesarcuellar.ledger.ledger.NewEntry;
import com.iamcesarcuellar.ledger.ledger.NewLine;
import com.iamcesarcuellar.ledger.ledger.Origin;
import com.iamcesarcuellar.ledger.ledger.Side;
import com.iamcesarcuellar.ledger.payments.PaymentStatus;
import com.iamcesarcuellar.ledger.payments.PaymentsProblems;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import com.iamcesarcuellar.ledger.payments.rail.IncomingOrder;
import com.iamcesarcuellar.ledger.payments.rail.RailAnswer;
import com.iamcesarcuellar.ledger.payments.rail.SettlementNotice;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Incoming payments, from the order the rail delivers to the entry that credits it (ADR 35, 36, 37).
 *
 * <ul>
 *   <li>An order is received, decided and answered in one short transaction, without an entry: accepted, or
 *       rejected with its reason. The same order again (the rail's transaction identifier with the same content)
 *       answers the same decision and changes nothing; the identifier with other content is AM05.</li>
 *   <li>Only the rail's word that it settled credits the money: one entry of kind incoming_payment debits the
 *       rail's clearing account (1100) and credits the wallet, in the transaction that leaves the payment
 *       completed. If the wallet no longer takes it, the entry credits 2600 and the payment is unapplied. If the
 *       rail says it did not settle, the payment fails with no entry.</li>
 *   <li>Each answer of the rail has one effect: the payment's row is locked first and its status decides; a
 *       repeated notice finds the payment resolved and changes nothing, and the ledger keeps one entry per payment
 *       anyway (a unique index).</li>
 * </ul>
 */
@Service
public class IncomingPaymentService {

    private static final Logger log = LoggerFactory.getLogger(IncomingPaymentService.class);
    private static final String COP = "COP";

    /** What the ledger answers to a delivered order. {@code repeated} when the order had arrived before. */
    public record Decision(boolean accepted, StatusReason reason, boolean repeated) {
    }

    private final PaymentRepository payments;
    private final KeyRepository keys;
    private final WalletDirectory wallets;
    private final SystemAccounts systemAccounts;
    private final Ledger ledger;
    private final PaymentsMetrics metrics;
    private final PaymentsProperties properties;
    private final ObservationRegistry observations;
    private final Clock clock;

    public IncomingPaymentService(PaymentRepository payments, KeyRepository keys, WalletDirectory wallets,
            SystemAccounts systemAccounts, Ledger ledger, PaymentsMetrics metrics, PaymentsProperties properties,
            ObservationRegistry observations, Clock clock) {
        this.payments = payments;
        this.keys = keys;
        this.wallets = wallets;
        this.systemAccounts = systemAccounts;
        this.ledger = ledger;
        this.metrics = metrics;
        this.properties = properties;
        this.observations = observations;
        this.clock = clock;
    }

    /**
     * Receives an order the rail delivered to one of the organization's participants and decides it: rejected
     * when the currency is not COP (AM03), the amount is not positive or over the limit (AM02), the key is not an
     * active key of one of its wallets (AC03) or the wallet is closed (AC04); accepted otherwise. No money moves.
     */
    @Transactional
    public Decision receive(IncomingOrder order) {
        return Observation.createNotStarted("ledger.payments.receive", observations)
                .contextualName("receive incoming payment")
                .observe(() -> {
                    UUID organizationId = order.organizationId();
                    IncomingPayment existing = payments.findByTransaction(organizationId, order.transactionId()).orElse(null);
                    if (existing != null) {
                        return repeated(existing, order);
                    }
                    WalletKey key = keys.findActive(organizationId, order.keyType(), order.keyValue()).orElse(null);
                    WalletSummary wallet = key == null ? null : wallets.find(organizationId, key.walletId()).orElse(null);
                    StatusReason rejection = decide(order, wallet);
                    Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
                    IncomingPayment payment = new IncomingPayment(Ids.newId(now), organizationId, order.participantId(),
                            order.transactionId(), order.messageId(), blank(order.endToEndId()), order.fingerprint(),
                            order.amount(), blank(order.currency()), blank(order.keyType()), blank(order.keyValue()),
                            order.creditorAccount(), blank(order.debtorName()), order.debtorAccount(),
                            blank(order.debtorParticipant()), order.reference(), wallet == null ? null : wallet.id(),
                            wallet == null ? null : wallet.accountId(), PaymentStatus.RECEIVED, null, order.orderedAt(), now,
                            null, null, null, null, null);
                    if (!payments.insertReceived(payment)) {
                        return repeated(payments.findByTransaction(organizationId, order.transactionId()).orElseThrow(), order);
                    }
                    payments.decide(payment.id(), rejection, now);
                    metrics.decided(rejection == null ? PaymentStatus.ACCEPTED : PaymentStatus.REJECTED, rejection,
                            order.orderedAt(), now);
                    return new Decision(rejection == null, rejection, false);
                });
    }

    /** Applies the rail's word on a transfer it delivered: settled credits it, rejected fails it. */
    @Transactional
    public void settle(SettlementNotice notice) {
        Observation.createNotStarted("ledger.payments.settle", observations)
                .contextualName("settle incoming payment")
                .observe(() -> {
                    IncomingPayment payment = payments.lockByTransaction(notice.organizationId(), notice.transactionId())
                            .orElse(null);
                    if (payment == null) {
                        metrics.messageRejected("unknown_payment");
                        throw PaymentsProblems.railMessageRejected("unknown_payment",
                                "No payment of this participant has that transaction identifier.");
                    }
                    apply(payment, notice.answer(), true);
                });
    }

    /** Applies what the rail answered to a status query about an accepted payment (the worker's path). */
    @Transactional
    public void applyAnswer(UUID organizationId, UUID paymentId, RailAnswer answer) {
        IncomingPayment payment = payments.lock(organizationId, paymentId).orElseThrow();
        if (payment.status() != PaymentStatus.ACCEPTED) {
            return;
        }
        if (answer.outcome() == RailAnswer.Outcome.NOT_FOUND) {
            // The rail has no record of the transfer, so it never settled it: no money arrived.
            fail(payment, StatusReason.MS03);
            return;
        }
        apply(payment, answer, false);
    }

    private void apply(IncomingPayment payment, RailAnswer answer, boolean notice) {
        switch (payment.status()) {
            case ACCEPTED -> {
                if (answer.outcome() == RailAnswer.Outcome.SETTLED) {
                    credit(payment);
                } else if (answer.outcome() == RailAnswer.Outcome.REJECTED) {
                    fail(payment, answer.reason() == null ? StatusReason.MS03 : answer.reason());
                }
            }
            case COMPLETED, UNAPPLIED, RETURNED, FAILED -> {
                boolean same = (answer.outcome() == RailAnswer.Outcome.SETTLED) == (payment.status() != PaymentStatus.FAILED);
                if (answer.isFinal() && !same) {
                    log.error("The rail says {} payment {} ({}) is {}", payment.status().code(), payment.id(),
                            payment.railTransactionId(), answer.outcome());
                    metrics.messageRejected("contradicts_outcome");
                    throw PaymentsProblems.railMessageRejected("contradicts_outcome",
                            "The payment already ended " + payment.status().code() + ", which the message contradicts.");
                }
                metrics.messageRepeated(notice ? "notice" : "query");
            }
            default -> {
                metrics.messageRejected("not_accepted");
                throw PaymentsProblems.railMessageRejected("not_accepted",
                        "The payment was " + payment.status().code() + ", not accepted: there is nothing to settle.");
            }
        }
    }

    /**
     * One entry for what the rail settled: the rail's clearing account (1100) to the wallet, or to 2600 when the
     * wallet no longer takes it. The wallet's status is read here, before the ledger locks its balance; if the
     * wallet closes in between, the ledger refuses the entry, this transaction rolls back, and the worker applies
     * the rail's answer again later, this time into 2600.
     */
    private void credit(IncomingPayment payment) {
        UUID organizationId = payment.organizationId();
        WalletSummary wallet = wallets.find(organizationId, payment.walletId()).orElseThrow();
        boolean applies = wallet.isActive();
        UUID clearing = systemAccount(organizationId, AccountPurpose.RAIL_CLEARING);
        UUID destination = applies ? payment.accountId() : systemAccount(organizationId, AccountPurpose.INCOMING_PAYMENTS_TO_RETURN);
        String description = applies
                ? "Incoming payment from " + shorten(payment.debtorName())
                : "Incoming payment from " + shorten(payment.debtorName()) + ", to return: the wallet was closed";
        Entry entry = ledger.record(new NewEntry(organizationId, EntryKind.INCOMING_PAYMENT, description, Actors.SYSTEM,
                new Origin(Origin.INCOMING_PAYMENT, payment.id()),
                List.of(new NewLine(clearing, Side.DEBIT, payment.amount(), COP),
                        new NewLine(destination, Side.CREDIT, payment.amount(), COP))));
        Instant now = after(payment.decidedAt());
        PaymentStatus outcome = applies ? PaymentStatus.COMPLETED : PaymentStatus.UNAPPLIED;
        payments.settled(payment.id(), outcome, entry.id(), now);
        metrics.resolved(outcome, null, payment.orderedAt(), now);
    }

    private void fail(IncomingPayment payment, StatusReason reason) {
        Instant now = after(payment.decidedAt());
        payments.failed(payment.id(), reason, now);
        metrics.resolved(PaymentStatus.FAILED, reason, payment.orderedAt(), now);
    }

    private StatusReason decide(IncomingOrder order, WalletSummary wallet) {
        if (!COP.equals(order.currency())) {
            return StatusReason.AM03;
        }
        if (order.amount() == null || order.amount() < 1 || order.amount() > properties.maxAmount()) {
            return StatusReason.AM02;
        }
        if (wallet == null || (order.creditorAccount() != null && !order.creditorAccount().equals(wallet.accountCode()))) {
            return StatusReason.AC03;
        }
        if (!wallet.isActive()) {
            return StatusReason.AC04;
        }
        return null;
    }

    /** The same order answers the same decision; the same identifier with other content is AM05 and changes nothing. */
    private Decision repeated(IncomingPayment existing, IncomingOrder order) {
        if (!MessageDigest.isEqual(existing.fingerprint(), order.fingerprint())) {
            metrics.messageRejected("duplicate_identifier");
            return new Decision(false, StatusReason.AM05, true);
        }
        metrics.messageRepeated("order");
        boolean accepted = existing.status() != PaymentStatus.REJECTED && existing.status() != PaymentStatus.RECEIVED;
        return new Decision(accepted, accepted ? null : existing.reason(), true);
    }

    private UUID systemAccount(UUID organizationId, AccountPurpose purpose) {
        return systemAccounts.posting(organizationId, purpose, COP)
                .orElseThrow(() -> new IllegalStateException("The chart has no " + purpose.code() + " account in COP"));
    }

    /** Now, never before {@code earlier}: each step of a payment comes after the one before. */
    private Instant after(Instant earlier) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        return earlier != null && now.isBefore(earlier) ? earlier : now;
    }

    private static String shorten(String name) {
        String text = name == null || name.isBlank() ? "an unnamed payer" : name.strip();
        return text.length() > 120 ? text.substring(0, 120).strip() : text;
    }

    private static String blank(String value) {
        return value == null ? "" : value;
    }
}
