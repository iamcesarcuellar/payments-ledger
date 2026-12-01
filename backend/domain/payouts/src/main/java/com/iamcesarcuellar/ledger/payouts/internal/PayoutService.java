package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountsProblems;
import com.iamcesarcuellar.ledger.accounts.SystemAccounts;
import com.iamcesarcuellar.ledger.accounts.WalletDirectory;
import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.ledger.Entry;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Ledger;
import com.iamcesarcuellar.ledger.ledger.NewEntry;
import com.iamcesarcuellar.ledger.ledger.NewLine;
import com.iamcesarcuellar.ledger.ledger.Origin;
import com.iamcesarcuellar.ledger.ledger.Side;
import com.iamcesarcuellar.ledger.payouts.CreditedTo;
import com.iamcesarcuellar.ledger.payouts.PayoutStatus;
import com.iamcesarcuellar.ledger.payouts.PayoutsProblems;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payouts of the active organization: requesting one, cancelling it before any batch takes it, and reading them.
 *
 * <p>A payout's money leaves the wallet the moment it is requested (ADR 59): one entry of kind payout_request debits the
 * wallet and credits 2300, and the ledger refuses it when the wallet does not have the amount available, so money set
 * apart by the release schedule or by any other hold never leaves. Every later step that moves money is one more entry
 * from the payout (ADR 60). A cancellation gives the money back to the wallet, or to 2700 when the wallet no longer
 * takes entries. No fee is charged. Locks follow ADR 66: the payout's row, then the balances through the ledger.
 */
@Service
public class PayoutService {

    /**
     * A payout with its wallet and its destination as they are now, the number of its batch, and, for one payout read on
     * its own, what each of the bank's files said of it and the return that waits for it to be paid, if one does.
     */
    public record PayoutDetail(
            Payout payout,
            WalletSummary wallet,
            Destination destination,
            Integer batchNumber,
            List<BankFileRepository.Answer> answers,
            BankFileRepository.WaitingReturn waitingReturn) {}

    /** A page of payouts and, when more remain, the identifier the next page starts after. */
    public record PayoutPage(List<PayoutDetail> items, UUID nextAfter) {}

    /** A payout to request: from a wallet to one of its destinations, an amount in minor units of COP. */
    public record NewPayout(UUID walletId, UUID destinationId, long amount) {}

    private final PayoutRepository payouts;
    private final DestinationRepository destinations;
    private final BatchRepository batches;
    private final BankFileRepository files;
    private final WalletDirectory wallets;
    private final SystemAccounts systemAccounts;
    private final Ledger ledger;
    private final PayoutsMetrics metrics;
    private final PayoutEvents events;
    private final PayoutsProperties properties;
    private final ObservationRegistry observations;
    private final Clock clock;

    public PayoutService(
            PayoutRepository payouts,
            DestinationRepository destinations,
            BatchRepository batches,
            BankFileRepository files,
            WalletDirectory wallets,
            SystemAccounts systemAccounts,
            Ledger ledger,
            PayoutsMetrics metrics,
            PayoutEvents events,
            PayoutsProperties properties,
            ObservationRegistry observations,
            Clock clock) {
        this.payouts = payouts;
        this.destinations = destinations;
        this.batches = batches;
        this.files = files;
        this.wallets = wallets;
        this.systemAccounts = systemAccounts;
        this.ledger = ledger;
        this.metrics = metrics;
        this.events = events;
        this.properties = properties;
        this.observations = observations;
        this.clock = clock;
    }

    /**
     * Requests a payout, inside the transaction of its idempotency key: the amount within the limits, an active wallet in
     * COP, an active destination of that same wallet, and the amount available in the wallet.
     */
    @Transactional
    public PayoutDetail request(ActiveOrganization active, NewPayout request, String requestKey) {
        active.require(Permission.PAYOUTS_REQUEST);
        return Observation.createNotStarted("ledger.payouts.request", observations)
                .contextualName("request payout")
                .observe(() -> {
                    UUID organizationId = active.organizationId();
                    if (request.amount() < properties.minAmount() || request.amount() > properties.maxAmount()) {
                        throw PayoutsProblems.amountOutOfRange(properties.minAmount(), properties.maxAmount());
                    }
                    WalletSummary wallet = wallets.find(organizationId, request.walletId())
                            .orElseThrow(AccountsProblems::walletNotFound);
                    if (!"COP".equals(wallet.currency())) {
                        throw PayoutsProblems.walletTakesNoPayouts(wallet.id(), PayoutsProblems.NoPayouts.CURRENCY);
                    }
                    if (!wallet.isActive()) {
                        throw PayoutsProblems.walletTakesNoPayouts(wallet.id(), PayoutsProblems.NoPayouts.CLOSED);
                    }
                    Destination destination = destinations
                            .find(organizationId, wallet.id(), request.destinationId())
                            .orElseThrow(PayoutsProblems::destinationNotFound);
                    if (!destination.isActive()) {
                        throw PayoutsProblems.destinationInactive(destination.id());
                    }
                    Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
                    UUID payoutId = Ids.newId(now);
                    Entry entry = ledger.record(new NewEntry(
                            organizationId,
                            EntryKind.PAYOUT_REQUEST,
                            "Payout to " + destinationText(destination),
                            active.actorId(),
                            new Origin(Origin.PAYOUT, payoutId),
                            List.of(
                                    new NewLine(wallet.accountId(), Side.DEBIT, request.amount(), "COP"),
                                    new NewLine(
                                            systemAccount(organizationId, AccountPurpose.PAYOUTS_IN_TRANSIT),
                                            Side.CREDIT,
                                            request.amount(),
                                            "COP"))));
                    Payout payout = new Payout(
                            payoutId,
                            organizationId,
                            wallet.id(),
                            wallet.accountId(),
                            destination.id(),
                            request.amount(),
                            "COP",
                            PayoutStatus.REQUESTED,
                            null,
                            null,
                            requestKey,
                            active.actorId(),
                            now,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            entry.id(),
                            null,
                            null,
                            null,
                            null);
                    payouts.insert(payout);
                    events.changed(payout, PayoutStatus.REQUESTED, null, null, null, null, entry.id());
                    metrics.step(PayoutStatus.REQUESTED, null);
                    return new PayoutDetail(payout, wallet, destination, null, List.of(), null);
                });
    }

    /**
     * Cancels a payout that no batch has taken yet: one entry of kind payout_cancellation gives the money back from 2300.
     * Cancelling a cancelled payout answers it as it is; a payout in a batch, or later, is 409 payout-not-cancellable.
     */
    @Transactional
    public PayoutDetail cancel(ActiveOrganization active, UUID payoutId) {
        active.require(Permission.PAYOUTS_REQUEST);
        UUID organizationId = active.organizationId();
        Payout payout = payouts.lock(organizationId, payoutId).orElseThrow(PayoutsProblems::payoutNotFound);
        if (payout.status() == PayoutStatus.CANCELLED) {
            return detail(organizationId, payout);
        }
        if (payout.status() != PayoutStatus.REQUESTED) {
            throw PayoutsProblems.notCancellable(payoutId, payout.status());
        }
        Instant now = after(payout.requestedAt());
        Destination destination = destinations
                .find(organizationId, payout.walletId(), payout.destinationId())
                .orElseThrow();
        CreditedBack back = creditBack(organizationId, payout);
        Entry entry = ledger.record(new NewEntry(
                organizationId,
                EntryKind.PAYOUT_CANCELLATION,
                "Payout to " + destinationText(destination) + " cancelled" + back.note(),
                active.actorId(),
                new Origin(Origin.PAYOUT, payout.id()),
                List.of(
                        new NewLine(
                                systemAccount(organizationId, AccountPurpose.PAYOUTS_IN_TRANSIT),
                                Side.DEBIT,
                                payout.amount(),
                                "COP"),
                        new NewLine(back.accountId(), Side.CREDIT, payout.amount(), "COP"))));
        payouts.cancelled(payout.id(), active.actorId(), entry.id(), back.creditedTo(), now);
        events.changed(payout, PayoutStatus.CANCELLED, null, null, null, back.creditedTo(), entry.id());
        metrics.step(PayoutStatus.CANCELLED, null);
        return detail(organizationId, payouts.find(organizationId, payoutId).orElseThrow());
    }

    @Transactional(readOnly = true)
    public PayoutDetail get(ActiveOrganization active, UUID payoutId) {
        active.require(Permission.PAYOUTS_VIEW);
        UUID organizationId = active.organizationId();
        return detail(
                organizationId, payouts.find(organizationId, payoutId).orElseThrow(PayoutsProblems::payoutNotFound));
    }

    /** One payout as it stands now, for whoever has already checked the caller's permission. */
    @Transactional(readOnly = true)
    public PayoutDetail detail(UUID organizationId, UUID payoutId) {
        return detail(
                organizationId, payouts.find(organizationId, payoutId).orElseThrow(PayoutsProblems::payoutNotFound));
    }

    /** The payout a request with that key wrote: a retry after its answer was lost finds it again. */
    @Transactional(readOnly = true)
    public java.util.Optional<PayoutDetail> byRequestKey(UUID organizationId, String requestKey) {
        return payouts.byRequestKey(organizationId, requestKey).map(payout -> detail(organizationId, payout));
    }

    @Transactional(readOnly = true)
    public PayoutPage list(ActiveOrganization active, PayoutFilter filter, UUID after, int limit) {
        active.require(Permission.PAYOUTS_VIEW);
        UUID organizationId = active.organizationId();
        List<Payout> rows = payouts.page(organizationId, filter, after, limit + 1);
        List<Payout> items = rows.size() <= limit ? rows : List.copyOf(rows.subList(0, limit));
        return new PayoutPage(
                describe(organizationId, items),
                rows.size() <= limit ? null : items.getLast().id());
    }

    /** Payouts as the API lists them: each with its wallet, its destination and the number of its batch. */
    public List<PayoutDetail> describe(UUID organizationId, List<Payout> items) {
        Map<UUID, WalletSummary> named = wallets.find(
                organizationId,
                items.stream()
                        .map(Payout::walletId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList());
        Map<UUID, Destination> sent = destinations.find(
                organizationId,
                items.stream().map(Payout::destinationId).distinct().toList());
        Map<UUID, Integer> numbers = batches.numbers(
                organizationId,
                items.stream()
                        .map(Payout::batchId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList());
        return items.stream()
                .map(payout -> new PayoutDetail(
                        payout,
                        named.get(payout.walletId()),
                        sent.get(payout.destinationId()),
                        payout.batchId() == null ? null : numbers.get(payout.batchId()),
                        List.of(),
                        null))
                .toList();
    }

    /** One payout on its own: what the bank's files said of it, and the return that waits for its payment. */
    private PayoutDetail detail(UUID organizationId, Payout payout) {
        PayoutDetail listed = describe(organizationId, List.of(payout)).getFirst();
        return new PayoutDetail(
                payout,
                listed.wallet(),
                listed.destination(),
                listed.batchNumber(),
                files.answersFor(payout.id()),
                files.waitingFor(payout.id()).orElse(null));
    }

    /** Where a payout's money goes back: its wallet while it takes entries, 2700 once it is closed. */
    public record CreditedBack(UUID accountId, CreditedTo creditedTo) {

        String note() {
            return creditedTo == CreditedTo.WALLET ? "" : ": the wallet was closed";
        }
    }

    /**
     * Where the payout's money goes back to. The wallet's status is read after the payout's row is locked; if the wallet
     * closes between this read and the entry, the ledger refuses the entry (account-closed), the transaction rolls back
     * and the answer is applied again later, when the wallet reads as closed.
     */
    public CreditedBack creditBack(UUID organizationId, Payout payout) {
        WalletSummary wallet = wallets.find(organizationId, payout.walletId()).orElseThrow();
        return wallet.isActive()
                ? new CreditedBack(payout.accountId(), CreditedTo.WALLET)
                : new CreditedBack(
                        systemAccount(organizationId, AccountPurpose.PAYOUTS_TO_RETURN), CreditedTo.PAYOUTS_TO_RETURN);
    }

    public UUID systemAccount(UUID organizationId, AccountPurpose purpose) {
        return systemAccounts
                .posting(organizationId, purpose, "COP")
                .orElseThrow(() -> new IllegalStateException("The chart has no " + purpose.code() + " account in COP"));
    }

    /** How an entry names a destination: the holder and the bank (its code when the directory did not name it). */
    static String destinationText(Destination destination) {
        String holder = destination.holderName().length() > 100
                ? destination.holderName().substring(0, 100).strip()
                : destination.holderName();
        String bankText = destination.bankName() == null ? "bank " + destination.bankCode() : destination.bankName();
        if (bankText.length() > 60) {
            bankText = bankText.substring(0, 60).strip();
        }
        return holder + " at " + bankText;
    }

    private Instant after(Instant earlier) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        return now.isBefore(earlier) ? earlier : now;
    }
}
