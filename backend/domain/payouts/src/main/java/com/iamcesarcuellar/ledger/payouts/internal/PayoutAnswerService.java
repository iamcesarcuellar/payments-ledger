package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.ledger.Entry;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Ledger;
import com.iamcesarcuellar.ledger.ledger.NewEntry;
import com.iamcesarcuellar.ledger.ledger.NewLine;
import com.iamcesarcuellar.ledger.ledger.Origin;
import com.iamcesarcuellar.ledger.ledger.Side;
import com.iamcesarcuellar.ledger.payouts.BankReason;
import com.iamcesarcuellar.ledger.payouts.PayoutStatus;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.TransactionAnswer;
import com.iamcesarcuellar.ledger.payouts.internal.BankFileRepository.Answer;
import com.iamcesarcuellar.ledger.payouts.internal.BankFileRepository.WaitingReturn;
import com.iamcesarcuellar.ledger.payouts.internal.PayoutService.CreditedBack;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies one transaction of a bank's file to its payout, once (ADR 64). It runs in a transaction of its own that locks
 * the payout's row, looks at where the payout stands and records, together with any effect, what the transaction did:
 *
 * <ul>
 *   <li>paid, for a sent payout: one entry of kind payout_settlement moves the amount from 2300 to 1200; a return that
 *       was waiting for this payment is applied right after, in the same transaction;</li>
 *   <li>rejected, for a sent payout: one entry of kind payout_rejection gives the amount back from 2300 to the wallet, or
 *       to 2700 when the wallet is closed, and the payout keeps the bank's reason;</li>
 *   <li>returned, for a paid payout: one entry of kind payout_return gives the amount back from 1200 to the wallet, or to
 *       2700; for a payout not paid yet (its report was lost or is late) the return waits, neither applied nor dropped;</li>
 *   <li>the same answer again is repeated and changes nothing; an answer that contradicts how the payout ended changes
 *       nothing and is recorded and counted as contradictory; an identifier that is no payout of the organization is
 *       recorded and counted as unknown.</li>
 * </ul>
 *
 * A payout whose batch the ledger has not seen acknowledged yet is left for later: nothing is recorded, and the file is
 * applied again once the batch is sent. No transaction moves the money of two payouts.
 */
@Service
public class PayoutAnswerService {

    private static final Logger log = LoggerFactory.getLogger(PayoutAnswerService.class);

    /** What applying a transaction did; deferred means nothing was recorded and it is tried again later. */
    public enum Outcome {
        APPLIED,
        REPEATED,
        CONTRADICTORY,
        UNKNOWN,
        WAITING,
        DEFERRED;

        String code() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private final PayoutRepository payouts;
    private final BankFileRepository files;
    private final PayoutService payoutService;
    private final Ledger ledger;
    private final PayoutsMetrics metrics;
    private final PayoutEvents events;
    private final Clock clock;

    public PayoutAnswerService(
            PayoutRepository payouts,
            BankFileRepository files,
            PayoutService payoutService,
            Ledger ledger,
            PayoutsMetrics metrics,
            PayoutEvents events,
            Clock clock) {
        this.payouts = payouts;
        this.files = files;
        this.payoutService = payoutService;
        this.ledger = ledger;
        this.metrics = metrics;
        this.events = events;
        this.clock = clock;
    }

    /** Applies one transaction of the file and records what it did, in one transaction. */
    @Transactional
    public Outcome apply(BankFile file, String messageId, TransactionAnswer answer) {
        UUID organizationId = file.organizationId();
        UUID payoutId = payoutId(answer.endToEndId());
        Optional<Payout> locked = payoutId == null ? Optional.empty() : payouts.lock(organizationId, payoutId);
        if (locked.isEmpty()) {
            log.warn(
                    "The bank's file {} names {}, which is no payout of organization {}",
                    file.bankFileId(),
                    answer.endToEndId(),
                    organizationId);
            return record(file, answer, null, Outcome.UNKNOWN);
        }
        Payout payout = locked.get();
        PayoutStatus status = payout.status();
        Outcome outcome = switch (answer.answer()) {
            case PAID ->
                switch (status) {
                    case SENT -> {
                        pay(payout, messageId);
                        yield Outcome.APPLIED;
                    }
                    case PAID, RETURNED -> Outcome.REPEATED;
                    case BATCHED -> Outcome.DEFERRED;
                    default -> Outcome.CONTRADICTORY;
                };
            case REJECTED ->
                switch (status) {
                    case SENT -> {
                        reject(payout, reason(answer), messageId);
                        yield Outcome.APPLIED;
                    }
                    case REJECTED -> Outcome.REPEATED;
                    case BATCHED -> Outcome.DEFERRED;
                    default -> Outcome.CONTRADICTORY;
                };
            case RETURNED ->
                switch (status) {
                    case PAID -> {
                        giveBack(payout, reason(answer), messageId);
                        yield Outcome.APPLIED;
                    }
                    case RETURNED -> Outcome.REPEATED;
                    case SENT, BATCHED -> {
                        files.keepWaiting(new WaitingReturn(
                                payout.id(), organizationId, file.id(), messageId, reason(answer), now()));
                        yield Outcome.WAITING;
                    }
                    default -> Outcome.CONTRADICTORY;
                };
        };
        if (outcome == Outcome.DEFERRED) {
            return outcome;
        }
        if (outcome == Outcome.CONTRADICTORY) {
            log.error(
                    "The bank's file {} says payout {} was {}, but it is {}: nothing changed",
                    file.bankFileId(),
                    payout.id(),
                    answer.answer().name().toLowerCase(Locale.ROOT),
                    status.code());
        }
        return record(file, answer, payout.id(), outcome);
    }

    private Outcome record(BankFile file, TransactionAnswer answer, UUID payoutId, Outcome outcome) {
        files.record(new Answer(
                file.id(),
                answer.position(),
                answer.endToEndId(),
                payoutId,
                answer.answer().name().toLowerCase(Locale.ROOT),
                answer.reason() == null ? null : answer.reason().code(),
                outcome.code(),
                now()));
        metrics.answer(answer.answer().name().toLowerCase(Locale.ROOT), outcome.code());
        return outcome;
    }

    /** Paid by the bank: 2300 to 1200; then the return that waited for this payment, if one did. */
    private void pay(Payout payout, String messageId) {
        UUID organizationId = payout.organizationId();
        Instant now = after(payout.sentAt());
        Entry entry = ledger.record(new NewEntry(
                organizationId,
                EntryKind.PAYOUT_SETTLEMENT,
                "Payout paid by the bank",
                Actors.SYSTEM,
                new Origin(Origin.PAYOUT, payout.id()),
                List.of(
                        new NewLine(
                                payoutService.systemAccount(organizationId, AccountPurpose.PAYOUTS_IN_TRANSIT),
                                Side.DEBIT,
                                payout.amount(),
                                "COP"),
                        new NewLine(
                                payoutService.systemAccount(organizationId, AccountPurpose.PAYOUT_BANK),
                                Side.CREDIT,
                                payout.amount(),
                                "COP"))));
        payouts.paid(payout.id(), entry.id(), messageId, now);
        events.changed(payout, PayoutStatus.PAID, payout.batchId(), payout.batchPosition(), null, null, entry.id());
        metrics.step(PayoutStatus.PAID, null);
        metrics.answered(PayoutStatus.PAID, payout.requestedAt(), now);
        Optional<WaitingReturn> waiting = files.waitingFor(payout.id());
        if (waiting.isPresent()) {
            Payout paid = payouts.find(organizationId, payout.id()).orElseThrow();
            giveBack(paid, waiting.get().reason(), waiting.get().messageId());
            files.waitingApplied(payout.id(), after(paid.paidAt()));
        }
    }

    /** Rejected by the bank: 2300 back to the wallet, or to 2700. */
    private void reject(Payout payout, BankReason reason, String messageId) {
        UUID organizationId = payout.organizationId();
        Instant now = after(payout.sentAt());
        CreditedBack back = payoutService.creditBack(organizationId, payout);
        Entry entry = ledger.record(new NewEntry(
                organizationId,
                EntryKind.PAYOUT_REJECTION,
                "Payout rejected by the bank (" + reason.code() + ")" + back.note(),
                Actors.SYSTEM,
                new Origin(Origin.PAYOUT, payout.id()),
                List.of(
                        new NewLine(
                                payoutService.systemAccount(organizationId, AccountPurpose.PAYOUTS_IN_TRANSIT),
                                Side.DEBIT,
                                payout.amount(),
                                "COP"),
                        new NewLine(back.accountId(), Side.CREDIT, payout.amount(), "COP"))));
        payouts.rejected(payout.id(), reason, entry.id(), back.creditedTo(), messageId, now);
        events.changed(
                payout,
                PayoutStatus.REJECTED,
                payout.batchId(),
                payout.batchPosition(),
                reason,
                back.creditedTo(),
                entry.id());
        metrics.step(PayoutStatus.REJECTED, reason);
        metrics.answered(PayoutStatus.REJECTED, payout.requestedAt(), now);
    }

    /** Returned by the bank after paying: 1200 back to the wallet, or to 2700. */
    private void giveBack(Payout payout, BankReason reason, String messageId) {
        UUID organizationId = payout.organizationId();
        Instant now = after(payout.paidAt());
        CreditedBack back = payoutService.creditBack(organizationId, payout);
        Entry entry = ledger.record(new NewEntry(
                organizationId,
                EntryKind.PAYOUT_RETURN,
                "Payout returned by the bank (" + reason.code() + ")" + back.note(),
                Actors.SYSTEM,
                new Origin(Origin.PAYOUT, payout.id()),
                List.of(
                        new NewLine(
                                payoutService.systemAccount(organizationId, AccountPurpose.PAYOUT_BANK),
                                Side.DEBIT,
                                payout.amount(),
                                "COP"),
                        new NewLine(back.accountId(), Side.CREDIT, payout.amount(), "COP"))));
        payouts.returned(payout.id(), reason, entry.id(), back.creditedTo(), messageId, now);
        events.changed(
                payout,
                PayoutStatus.RETURNED,
                payout.batchId(),
                payout.batchPosition(),
                reason,
                back.creditedTo(),
                entry.id());
        metrics.step(PayoutStatus.RETURNED, reason);
    }

    private static BankReason reason(TransactionAnswer answer) {
        return answer.reason() == null ? BankReason.MS03 : answer.reason();
    }

    /** The payout an end-to-end identifier names: its identifier without hyphens. */
    static UUID payoutId(String endToEndId) {
        if (endToEndId == null || !endToEndId.matches("[0-9a-fA-F]{32}")) {
            return null;
        }
        String hex = endToEndId.toLowerCase(Locale.ROOT);
        return UUID.fromString(hex.substring(0, 8) + "-" + hex.substring(8, 12) + "-" + hex.substring(12, 16) + "-"
                + hex.substring(16, 20) + "-" + hex.substring(20));
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    private Instant after(Instant earlier) {
        Instant now = now();
        return earlier != null && now.isBefore(earlier) ? earlier : now;
    }
}
