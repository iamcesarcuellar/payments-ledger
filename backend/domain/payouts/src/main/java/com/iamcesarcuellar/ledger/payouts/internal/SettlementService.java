package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountsProblems;
import com.iamcesarcuellar.ledger.accounts.HolderKind;
import com.iamcesarcuellar.ledger.accounts.WalletDirectory;
import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import com.iamcesarcuellar.ledger.common.reports.ReportLimits;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.ledger.AccountActivity;
import com.iamcesarcuellar.ledger.ledger.AccountActivity.Activity;
import com.iamcesarcuellar.ledger.ledger.AccountActivity.ActivityLine;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Origin;
import com.iamcesarcuellar.ledger.payments.PaymentFigures;
import com.iamcesarcuellar.ledger.payments.PaymentFigures.Credited;
import com.iamcesarcuellar.ledger.payments.PaymentFigures.Refunded;
import com.iamcesarcuellar.ledger.payments.PaymentFigures.Returned;
import com.iamcesarcuellar.ledger.payouts.CreditedTo;
import com.iamcesarcuellar.ledger.payouts.PayoutsProblems;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A merchant's settlement for a period [from, to) (ADR 105), in one snapshot. It is built from the lines of the merchant
 * wallet's account in the ledger, each put in its place by what its entry comes from: the payments credited (with their
 * amount, fee, VAT on the fee and withholdings, as payments and pricing wrote them), the returns and refunds, the payouts
 * requested, cancelled and given back to the wallet, and whatever else moved the wallet (a manual entry, a reversal). What
 * ties it to the ledger: the opening balance, plus what the report adds, minus what it subtracts, gives the closing
 * balance, which is the ledger's balance of the wallet at the end; with the period running until now it is also the
 * wallet's materialized balance in the same snapshot. Payouts paid, and those the bank rejected or returned after the
 * wallet was closed (credited to 2700), are shown too, but do not move the wallet. What the release schedule still keeps
 * apart at the end is shown apart: it is in the balance, not in what is available. Payments' and pricing's tables are
 * never read here: their figures come through payments' entry point, and the ledger's through its own.
 */
@Service
public class SettlementService {

    /** How many operations and how much they move, in minor units. */
    public record Category(long count, long amount) {

        static final Category NONE = new Category(0, 0);

        Category plus(long amount) {
            return new Category(count + 1, this.amount + amount);
        }
    }

    /** The payments credited in the period: their amount and what they were charged, and the net the wallet kept. */
    public record Payments(long count, long gross, long fee, long vat, long withholdings, long net) {}

    /** Payouts by step in the period; {@code backToWallet} of a rejection or a return, the rest went to 2700. */
    public record Payouts(
            Category requested,
            Category cancelled,
            Category paid,
            Category rejected,
            Category rejectedToWallet,
            Category returned,
            Category returnedToWallet) {}

    /**
     * One operation of the period, with its identifiers: {@code type} is payment, return, refund, payout_requested,
     * payout_cancelled, payout_paid, payout_rejected, payout_returned or other. {@code walletEffect} is what it did to
     * the wallet's balance (zero for what did not move it).
     */
    public record Operation(
            String type,
            UUID operationId,
            UUID paymentId,
            UUID entryId,
            String entryKind,
            Instant recordedAt,
            Long gross,
            Long fee,
            Long vat,
            Long withholdings,
            Long payoutAmount,
            long walletEffect,
            CreditedTo creditedTo) {}

    /** One of the settlement's equalities, with both of its sides. */
    public record Check(String name, long left, long right, boolean holds) {}

    public record Settlement(
            WalletSummary wallet,
            Instant from,
            Instant to,
            Instant asOf,
            long openingBalance,
            Payments payments,
            Category returns,
            Category refunds,
            Payouts payouts,
            Category otherCredits,
            Category otherDebits,
            long added,
            long subtracted,
            long computedClosing,
            long closingBalance,
            Long ledgerBalance,
            long releaseHeld,
            int releaseHolds,
            List<Check> checks,
            boolean balanced,
            List<Operation> operations) {}

    private final WalletDirectory wallets;
    private final AccountActivity activity;
    private final PaymentFigures figures;
    private final PayoutRepository payouts;
    private final ReportLimits limits;
    private final Clock clock;

    public SettlementService(
            WalletDirectory wallets,
            AccountActivity activity,
            PaymentFigures figures,
            PayoutRepository payouts,
            ReportLimits limits,
            Clock clock) {
        this.wallets = wallets;
        this.activity = activity;
        this.figures = figures;
        this.payouts = payouts;
        this.limits = limits;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Settlement read(ActiveOrganization active, UUID walletId, Instant from, Instant to) {
        active.require(Permission.REPORTS_VIEW);
        Instant asOf = clock.instant();
        limits.checkPeriod(from, to == null ? asOf : to);
        UUID organizationId = active.organizationId();
        WalletSummary wallet = wallets.find(organizationId, walletId).orElseThrow(AccountsProblems::walletNotFound);
        if (wallet.holderKind() != HolderKind.MERCHANT) {
            throw PayoutsProblems.walletNotAMerchant(walletId);
        }
        Activity lines = activity.read(organizationId, wallet.accountId(), from, to, Origin.INCOMING_PAYMENT);
        String normal = lines.normalSide();

        Set<UUID> paymentIds = new LinkedHashSet<>();
        Set<UUID> returnIds = new LinkedHashSet<>();
        Set<UUID> refundIds = new LinkedHashSet<>();
        for (ActivityLine line : lines.lines()) {
            if (line.kind() == EntryKind.INCOMING_PAYMENT && line.origin() != null) {
                paymentIds.add(line.origin().id());
            } else if (line.kind() == EntryKind.HOLD_CAPTURE && line.holdOrigin() != null) {
                if (Origin.PAYMENT_RETURN.equals(line.holdOrigin().type())) {
                    returnIds.add(line.holdOrigin().id());
                } else if (Origin.PAYMENT_REFUND.equals(line.holdOrigin().type())) {
                    refundIds.add(line.holdOrigin().id());
                }
            }
        }
        Map<UUID, Returned> returned = figures.returns(organizationId, returnIds);
        Map<UUID, Refunded> refunded = figures.refunds(organizationId, refundIds);
        Set<UUID> chargedPayments = new LinkedHashSet<>(paymentIds);
        returned.values().forEach(item -> chargedPayments.add(item.paymentId()));
        Map<UUID, Credited> credited = figures.payments(organizationId, chargedPayments);

        long payCount = 0;
        long gross = 0;
        long fee = 0;
        long vat = 0;
        long withholdings = 0;
        long net = 0;
        int chargesMatching = 0;
        Category returns = Category.NONE;
        Category refunds = Category.NONE;
        Category requested = Category.NONE;
        Category cancelled = Category.NONE;
        Category rejectedToWallet = Category.NONE;
        Category returnedToWallet = Category.NONE;
        Category otherCredits = Category.NONE;
        Category otherDebits = Category.NONE;
        List<Operation> operations = new ArrayList<>();
        // A payment's entry credits the wallet with the amount and debits it with each charge (ADR 52): its lines on
        // the
        // wallet are taken together, and their sum is the net it kept.
        record PaymentEntry(UUID paymentId, UUID entryId, Instant recordedAt, long[] effect) {}
        java.util.Map<UUID, PaymentEntry> paymentEntries = new java.util.LinkedHashMap<>();
        for (ActivityLine line : lines.lines()) {
            long effect = line.side().code().equals(normal) ? line.amount() : -line.amount();
            String kind = line.kind().code();
            if (line.kind() == EntryKind.INCOMING_PAYMENT && line.origin() != null) {
                paymentEntries.computeIfAbsent(
                                line.entryId(),
                                id -> new PaymentEntry(line.origin().id(), id, line.recordedAt(), new long[1]))
                        .effect()[0] += effect;
            } else if (line.kind() == EntryKind.HOLD_CAPTURE
                    && line.holdOrigin() != null
                    && effect < 0
                    && Origin.PAYMENT_RETURN.equals(line.holdOrigin().type())) {
                Returned item = returned.get(line.holdOrigin().id());
                returns = returns.plus(-effect);
                operations.add(new Operation(
                        "return",
                        line.holdOrigin().id(),
                        item == null ? null : item.paymentId(),
                        line.entryId(),
                        kind,
                        line.recordedAt(),
                        item == null ? null : item.amount(),
                        null,
                        null,
                        null,
                        null,
                        effect,
                        null));
            } else if (line.kind() == EntryKind.HOLD_CAPTURE
                    && line.holdOrigin() != null
                    && effect < 0
                    && Origin.PAYMENT_REFUND.equals(line.holdOrigin().type())) {
                Refunded item = refunded.get(line.holdOrigin().id());
                refunds = refunds.plus(-effect);
                operations.add(new Operation(
                        "refund",
                        line.holdOrigin().id(),
                        item == null ? null : item.paymentId(),
                        line.entryId(),
                        kind,
                        line.recordedAt(),
                        item == null ? null : item.amount(),
                        null,
                        null,
                        null,
                        null,
                        effect,
                        null));
            } else if (line.kind() == EntryKind.PAYOUT_REQUEST && effect < 0) {
                requested = requested.plus(-effect);
                operations.add(new Operation(
                        "payout_requested",
                        originId(line),
                        null,
                        line.entryId(),
                        kind,
                        line.recordedAt(),
                        null,
                        null,
                        null,
                        null,
                        -effect,
                        effect,
                        null));
            } else if (line.kind() == EntryKind.PAYOUT_CANCELLATION && effect > 0) {
                cancelled = cancelled.plus(effect);
                operations.add(new Operation(
                        "payout_cancelled",
                        originId(line),
                        null,
                        line.entryId(),
                        kind,
                        line.recordedAt(),
                        null,
                        null,
                        null,
                        null,
                        effect,
                        effect,
                        CreditedTo.WALLET));
            } else if (line.kind() == EntryKind.PAYOUT_REJECTION && effect > 0) {
                rejectedToWallet = rejectedToWallet.plus(effect);
                operations.add(new Operation(
                        "payout_rejected",
                        originId(line),
                        null,
                        line.entryId(),
                        kind,
                        line.recordedAt(),
                        null,
                        null,
                        null,
                        null,
                        effect,
                        effect,
                        CreditedTo.WALLET));
            } else if (line.kind() == EntryKind.PAYOUT_RETURN && effect > 0) {
                returnedToWallet = returnedToWallet.plus(effect);
                operations.add(new Operation(
                        "payout_returned",
                        originId(line),
                        null,
                        line.entryId(),
                        kind,
                        line.recordedAt(),
                        null,
                        null,
                        null,
                        null,
                        effect,
                        effect,
                        CreditedTo.WALLET));
            } else {
                if (effect >= 0) {
                    otherCredits = otherCredits.plus(effect);
                } else {
                    otherDebits = otherDebits.plus(-effect);
                }
                operations.add(new Operation(
                        "other",
                        originId(line),
                        null,
                        line.entryId(),
                        kind,
                        line.recordedAt(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        effect,
                        null));
            }
        }

        for (PaymentEntry entry : paymentEntries.values()) {
            long effect = entry.effect()[0];
            Credited payment = credited.get(entry.paymentId());
            payCount++;
            net += effect;
            if (payment != null) {
                gross += payment.amount();
                fee += payment.fee();
                vat += payment.vat();
                withholdings += payment.withholdings();
                if (payment.net() == effect
                        && payment.amount() - payment.fee() - payment.vat() - payment.withholdings() == effect) {
                    chargesMatching++;
                }
            }
            operations.add(new Operation(
                    "payment",
                    entry.paymentId(),
                    entry.paymentId(),
                    entry.entryId(),
                    EntryKind.INCOMING_PAYMENT.code(),
                    entry.recordedAt(),
                    payment == null ? null : payment.amount(),
                    payment == null ? null : payment.fee(),
                    payment == null ? null : payment.vat(),
                    payment == null ? null : payment.withholdings(),
                    null,
                    effect,
                    null));
        }
        long added = net
                + cancelled.amount()
                + rejectedToWallet.amount()
                + returnedToWallet.amount()
                + otherCredits.amount();
        long subtracted = returns.amount() + refunds.amount() + requested.amount() + otherDebits.amount();

        // What the payouts' own steps say of the period, for what did not move the wallet: paid, and given back to
        // 2700.
        Category paid = Category.NONE;
        Category rejected = rejectedToWallet;
        Category returnedPayouts = returnedToWallet;
        for (Payout payout : payouts.withStepsIn(organizationId, walletId, from, to)) {
            // Cancelled when its wallet no longer took entries: the money went to 2700, not back to the wallet, so no
            // line of the wallet shows it, and the figure of cancellations, which the wallet's balance adds, leaves it
            // out; the operation still says where the request ended.
            if (within(payout.cancelledAt(), from, to) && payout.creditedTo() == CreditedTo.PAYOUTS_TO_RETURN) {
                operations.add(new Operation(
                        "payout_cancelled",
                        payout.id(),
                        null,
                        payout.cancellationEntryId(),
                        EntryKind.PAYOUT_CANCELLATION.code(),
                        payout.cancelledAt(),
                        null,
                        null,
                        null,
                        null,
                        payout.amount(),
                        0,
                        CreditedTo.PAYOUTS_TO_RETURN));
            }
            if (within(payout.paidAt(), from, to)) {
                paid = paid.plus(payout.amount());
                operations.add(new Operation(
                        "payout_paid",
                        payout.id(),
                        null,
                        payout.settlementEntryId(),
                        EntryKind.PAYOUT_SETTLEMENT.code(),
                        payout.paidAt(),
                        null,
                        null,
                        null,
                        null,
                        payout.amount(),
                        0,
                        null));
            }
            if (within(payout.rejectedAt(), from, to) && payout.creditedTo() == CreditedTo.PAYOUTS_TO_RETURN) {
                rejected = rejected.plus(payout.amount());
                operations.add(new Operation(
                        "payout_rejected",
                        payout.id(),
                        null,
                        payout.rejectionEntryId(),
                        EntryKind.PAYOUT_REJECTION.code(),
                        payout.rejectedAt(),
                        null,
                        null,
                        null,
                        null,
                        payout.amount(),
                        0,
                        CreditedTo.PAYOUTS_TO_RETURN));
            }
            if (within(payout.returnedAt(), from, to) && payout.creditedTo() == CreditedTo.PAYOUTS_TO_RETURN) {
                returnedPayouts = returnedPayouts.plus(payout.amount());
                operations.add(new Operation(
                        "payout_returned",
                        payout.id(),
                        null,
                        payout.returnEntryId(),
                        EntryKind.PAYOUT_RETURN.code(),
                        payout.returnedAt(),
                        null,
                        null,
                        null,
                        null,
                        payout.amount(),
                        0,
                        CreditedTo.PAYOUTS_TO_RETURN));
            }
        }
        operations.sort(Comparator.comparing(Operation::recordedAt)
                .thenComparing(operation -> String.valueOf(operation.entryId())));
        limits.checkRows("merchant settlement", operations.size() + 40L);

        long computed = lines.openingBalance() + added - subtracted;
        List<Check> checks = new ArrayList<>();
        checks.add(new Check(
                "opening_plus_additions_minus_subtractions_equals_closing",
                computed,
                lines.closingBalance(),
                computed == lines.closingBalance()));
        if (to == null) {
            checks.add(new Check(
                    "closing_equals_ledger_balance",
                    lines.closingBalance(),
                    lines.ledgerBalance(),
                    lines.ledgerBalance() == lines.closingBalance()));
        }
        checks.add(new Check("payment_charges_as_recorded", chargesMatching, payCount, chargesMatching == payCount));
        boolean balanced = checks.stream().allMatch(Check::holds);
        return new Settlement(
                wallet,
                from,
                to,
                asOf,
                lines.openingBalance(),
                new Payments(payCount, gross, fee, vat, withholdings, net),
                returns,
                refunds,
                new Payouts(requested, cancelled, paid, rejected, rejectedToWallet, returnedPayouts, returnedToWallet),
                otherCredits,
                otherDebits,
                added,
                subtracted,
                computed,
                lines.closingBalance(),
                lines.ledgerBalance(),
                lines.heldAtEnd(),
                lines.holdsAtEnd(),
                checks,
                balanced,
                operations);
    }

    private static UUID originId(ActivityLine line) {
        return line.origin() == null ? null : line.origin().id();
    }

    private static boolean within(Instant at, Instant from, Instant to) {
        return at != null && !at.isBefore(from) && (to == null || at.isBefore(to));
    }
}
