package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.accounts.AccountOrigin;
import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountSummary;
import com.iamcesarcuellar.ledger.accounts.AccountType;
import com.iamcesarcuellar.ledger.accounts.NormalSide;
import com.iamcesarcuellar.ledger.common.ids.ActorKind;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.ledger.Entry;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Line;
import com.iamcesarcuellar.ledger.ledger.Side;
import com.iamcesarcuellar.ledger.ledger.internal.EntryService.EntryDetail;
import com.iamcesarcuellar.ledger.ledger.internal.EntryService.Trail;
import com.iamcesarcuellar.ledger.ledger.internal.EntrySummary;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** Response bodies of the ledger endpoints. Amounts are integers of each currency's minor unit. */
public final class LedgerResponses {

    private LedgerResponses() {}

    /**
     * What an entry moves in one currency: its debits, which equal its credits. Named apart from an account's totals,
     * whose schema has other members (ADR 286).
     */
    @Schema(name = "EntryTotalResponse")
    public record TotalResponse(
            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(
                    description = "The total of the entry's debit lines in this currency, equal to the total"
                            + " of its credit lines, in the minor unit of its currency.")
            long amount) {}

    /** The operation an entry comes from; manual entries and reversals have none. */
    public record OriginResponse(
            @Schema(
                    description = "The type of operation, in lowercase words joined by underscores. The API"
                            + " writes these: `hold`: the hold whose capture the entry records;"
                            + " `incoming_payment`: an incoming payment; `payment_return`: the return of an"
                            + " incoming payment; `payment_refund`: the refund of part or all of an incoming"
                            + " payment, which only holds come from; `payout`: a payout by bank batch;"
                            + " `reconciliation_resolution`: the approved adjustment of a reconciliation"
                            + " difference.",
                    pattern = "^[a-z]+(_[a-z]+)*$")
            String type,

            @Schema(
                    description = "The operation's identifier: the hold's, the payment's, the return's, the"
                            + " refund's, the payout's or the adjustment's.")
            UUID id) {}

    /** The account of a line, named as the chart names it; system accounts also carry their purpose. */
    public record LineAccountResponse(
            @Schema(description = "The account's identifier.")
            UUID id,

            @Schema(description = "The account's code.") String code,

            @Schema(description = "The account's name, as it is now.")
            String name,

            @Schema(
                    description = "Who manages the account. `system`: part of the chart every organization"
                            + " starts with, never renamed, closed or reopened through the API; `custom`:"
                            + " created by the organization; `wallet`: a wallet's account, opened with the"
                            + " wallet and closed or reopened only through it.")
            AccountOrigin origin,

            @Schema(
                    description = "The role of a system account; null for any other account. `assets`: the"
                            + " assets group; `rail_clearing`: money in transit through the simulated"
                            + " instant-payment rail until it settles; `payout_bank`: the account at the"
                            + " simulated bank that payouts are paid from, one per currency; `liabilities`:"
                            + " the liabilities group; `customer_wallets`: the group of customers' wallet"
                            + " accounts; `merchant_wallets`: the group of merchants' wallet accounts;"
                            + " `payouts_in_transit`: payouts that left their wallet and that the bank has"
                            + " not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed;"
                            + " `withholdings_payable`: the taxes withheld, still owed;"
                            + " `incoming_payments_to_return`: incoming payments the rail settled for a"
                            + " wallet that no longer took them, owed back to the payer;"
                            + " `payouts_to_return`: payouts that came back when their wallet no longer took"
                            + " entries, owed to its holder; `unidentified_rail_funds`: money the rail's"
                            + " settlement file shows and the ledger has not identified, owed until it is;"
                            + " `equity`: the equity group; `capital`: the capital the owners contributed;"
                            + " `income`: the income group; `fee_income`: the fees merchants are charged on"
                            + " incoming payments; `expenses`: the expenses group; `rail_costs`: what the"
                            + " rail charges, which no operation posts to; `bank_costs`: what the bank"
                            + " charges for batches, which no operation posts to;"
                            + " `reconciliation_adjustments`: the adjusting entries that settle"
                            + " reconciliation differences.")
            AccountPurpose purpose) {

        static LineAccountResponse of(UUID accountId, AccountSummary account) {
            return account == null
                    ? new LineAccountResponse(accountId, null, null, null, null)
                    : new LineAccountResponse(
                            account.id(), account.code(), account.name(), account.origin(), account.purpose());
        }
    }

    public record LineResponse(
            @Schema(description = "The line's number in the entry, from 1, in the order the lines were given.")
            int number,

            @Schema(description = "The account the line moves, as it is now.")
            LineAccountResponse account,

            @Schema(
                    description = "The side of the line. `debit`: raises an asset or expense account and"
                            + " lowers the others; `credit`: raises a liability, equity or income account and"
                            + " lowers the others.")
            Side side,

            @Schema(description = "The line's amount, in the minor unit of its currency.")
            long amount,

            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency) {}

    /** One line in a T account: the entry and the line it is, and its amount. */
    public record TLineResponse(
            @Schema(description = "The identifier of the entry the line belongs to.")
            UUID entryId,

            @Schema(description = "The line's number in its entry.")
            int number,

            @Schema(description = "The line's amount, in the minor unit of its currency.")
            long amount) {}

    /**
     * An account as a T (ADR 118): debits on the left, credits on the right, the total of each side, the account's normal
     * side (debit for assets and expenses, credit for the rest), and what the lines do to its balance on that side:
     * {@code change} (positive when it grows) and {@code effect}, increase, decrease or none.
     */
    public record TAccountResponse(
            @Schema(description = "The account, as it is now.")
            LineAccountResponse account,

            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(
                    description = "The account's class in the chart, the same as its parent's. `asset`: what"
                            + " the organization owns or is owed; `liability`: what it owes; `equity`: the"
                            + " owners' stake; `income`: what it earns; `expense`: what it spends.")
            AccountType type,

            @Schema(
                    description = "The side on which the balance grows, set by the type. `debit`: debits"
                            + " raise the balance, for assets and expenses; `credit`: credits raise it, for"
                            + " the other types.")
            NormalSide normalSide,

            @Schema(
                    description = "The account's debit lines in this currency, the left side of the T, in"
                            + " recording order.")
            List<TLineResponse> debits,

            @Schema(
                    description = "The account's credit lines in this currency, the right side of the T, in"
                            + " recording order.")
            List<TLineResponse> credits,

            @Schema(description = "The sum of the debit lines, in the minor unit of its currency.")
            long totalDebits,

            @Schema(description = "The sum of the credit lines, in the minor unit of its currency.")
            long totalCredits,

            @Schema(
                    description = "What the lines do to the balance on the account's normal side, in the minor"
                            + " unit of its currency: positive when it grows, negative when it falls.")
            long change,

            @Schema(
                    description = "What the lines do to the balance. `increase`: it grows; `decrease`: it"
                            + " falls; `none`: it does not change.",
                    allowableValues = {"increase", "decrease", "none"})
            String effect) {}

    /** In one currency, the debits equal the credits. */
    public record BalanceCheckResponse(
            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(description = "The sum of the debit lines in this currency, in the minor unit of its currency.")
            long debits,

            @Schema(description = "The sum of the credit lines in this currency, in the minor unit of its currency.")
            long credits,

            @Schema(description = "Whether the debits equal the credits.")
            boolean balanced) {}

    /**
     * The trail of one or several operations (ADR 118): their entries in the order they were recorded, each with its T
     * accounts, the net effect of all of them on every account they touch, and the check of debits and credits per currency.
     */
    public record TrailResponse(
            @Schema(
                    description = "The entries that come from the operations named, in recording order, each"
                            + " with its lines and T accounts; empty when none does.")
            List<EntryResponse> entries,

            @Schema(
                    description = "The T accounts of all the entries together, one per account and currency,"
                            + " in the order each first appears.")
            List<TAccountResponse> netEffect,

            @Schema(
                    description = "The debits and credits of all the entries together, one check per"
                            + " currency, ordered by currency.")
            List<BalanceCheckResponse> checks) {

        static TrailResponse of(Trail trail) {
            List<Entry> entries =
                    trail.entries().stream().map(EntryDetail::entry).toList();
            return new TrailResponse(
                    trail.entries().stream().map(EntryResponse::of).toList(),
                    tAccountsOf(entries, trail.accounts()),
                    checksOf(entries));
        }
    }

    /** The T accounts of the lines of these entries, in the order each account first appears. */
    static List<TAccountResponse> tAccountsOf(List<Entry> entries, Map<UUID, AccountSummary> accounts) {
        Map<String, Line> firstLine = new java.util.LinkedHashMap<>();
        Map<String, List<TLineResponse>> debitLines = new java.util.HashMap<>();
        Map<String, List<TLineResponse>> creditLines = new java.util.HashMap<>();
        for (Entry entry : entries) {
            for (Line line : entry.lines()) {
                String key = line.accountId() + "/" + line.currency();
                firstLine.putIfAbsent(key, line);
                (line.side() == Side.DEBIT ? debitLines : creditLines)
                        .computeIfAbsent(key, ignored -> new java.util.ArrayList<>())
                        .add(new TLineResponse(entry.id(), line.number(), line.amount()));
            }
        }
        List<TAccountResponse> result = new java.util.ArrayList<>();
        firstLine.forEach((key, line) -> {
            AccountSummary account = accounts.get(line.accountId());
            List<TLineResponse> left = debitLines.getOrDefault(key, List.of());
            List<TLineResponse> right = creditLines.getOrDefault(key, List.of());
            long debits = left.stream().mapToLong(TLineResponse::amount).reduce(0, Math::addExact);
            long credits = right.stream().mapToLong(TLineResponse::amount).reduce(0, Math::addExact);
            NormalSide normal = account == null ? null : account.type().normalSide();
            long change = normal == NormalSide.CREDIT ? credits - debits : debits - credits;
            String effect = normal == null ? null : change > 0 ? "increase" : change < 0 ? "decrease" : "none";
            result.add(new TAccountResponse(
                    LineAccountResponse.of(line.accountId(), account),
                    line.currency(),
                    account == null ? null : account.type(),
                    normal,
                    List.copyOf(left),
                    List.copyOf(right),
                    debits,
                    credits,
                    change,
                    effect));
        });
        return result;
    }

    /** Debits and credits of these entries per currency. */
    static List<BalanceCheckResponse> checksOf(List<Entry> entries) {
        Map<String, long[]> totals = new TreeMap<>();
        for (Entry entry : entries) {
            for (Line line : entry.lines()) {
                long[] sum = totals.computeIfAbsent(line.currency(), currency -> new long[2]);
                sum[line.side() == Side.DEBIT ? 0 : 1] =
                        Math.addExact(sum[line.side() == Side.DEBIT ? 0 : 1], line.amount());
            }
        }
        List<BalanceCheckResponse> checks = new java.util.ArrayList<>();
        totals.forEach(
                (currency, sum) -> checks.add(new BalanceCheckResponse(currency, sum[0], sum[1], sum[0] == sum[1])));
        return checks;
    }

    /**
     * A journal entry with its lines. {@code reverses} names the entry a reversal undoes, and
     * {@code reversedBy} the reversal of an entry that has one. {@code recordedAt} is the instant the
     * server recorded it, its only date. {@code reversible} says whether the API reverses it by hand: not for a
     * reversal, an entry reversed already, or an entry an operation recorded (a payment's, a return's, the capture
     * of a hold that comes from an operation), which only its operation undoes.
     */
    public record EntryResponse(
            @Schema(description = "The entry's identifier.") UUID id,

            @Schema(
                    description = "Why the entry exists. `manual`: recorded by hand through the API;"
                            + " `reversal`: undoes another entry; `hold_capture`: moves the money a hold set"
                            + " aside; `incoming_payment`: credits an incoming payment the simulated"
                            + " instant-payment rail settled; `payment_return`: gives back, through the rail,"
                            + " a payment that could not be applied, or what a returned payment was charged;"
                            + " `payout_request`: takes a payout's money out of its wallet into payouts in"
                            + " transit; `payout_cancellation`: gives back the money of a payout cancelled"
                            + " before any batch; `payout_settlement`: records that the simulated bank paid a"
                            + " payout, from the payout bank account; `payout_rejection`: gives back the"
                            + " money of a payout the bank rejected; `payout_return`: gives back, from the"
                            + " payout bank account, the money of a payout the bank returned after paying"
                            + " it; `reconciliation_adjustment`: settles a difference reconciliation found"
                            + " between the rail's clearing account and its settlement file.")
            EntryKind kind,

            @Schema(description = "What the entry records; a reversal recorded without one has the original's.")
            String description,

            @Schema(description = "When the entry was recorded; an entry has no other date.")
            Instant recordedAt,

            @Schema(
                    description = "Who recorded the entry: a person's or an API token's identifier, or"
                            + " `00000000-0000-0000-0000-000000000000` for the system.")
            UUID recordedBy,

            @Schema(
                    description = "What kind of actor recorded the entry. `person`: a person signed in;"
                            + " `token`: an API token of the organization; `system`: the system itself.")
            ActorKind recordedByKind,

            @Schema(description = "The operation the entry comes from; null for manual entries and reversals.")
            OriginResponse origin,

            @Schema(description = "The identifier of the entry this reversal undoes; null for any other kind.")
            UUID reverses,

            @Schema(description = "The identifier of the reversal that undoes this entry; null while it has none.")
            UUID reversedBy,

            @Schema(
                    description = "Whether the entry can be reversed through the API: false for a reversal,"
                            + " for an entry reversed already, and for an entry an operation recorded,"
                            + " including the capture of a hold that comes from an operation, which only that"
                            + " operation undoes.")
            boolean reversible,

            @Schema(description = "What the entry moves, one total per currency, ordered by currency.")
            List<TotalResponse> totals,

            @Schema(description = "The entry's lines, by number.")
            List<LineResponse> lines,

            @Schema(description = "The number of the seal that holds the entry; null while it waits for a seal.")
            Long sealNumber,

            @Schema(
                    description = "The entry's T accounts, one per account and currency, in the order each"
                            + " first appears in the lines.")
            List<TAccountResponse> tAccounts,

            @Schema(description = "The entry's debits and credits, one check per currency, ordered by currency.")
            List<BalanceCheckResponse> checks) {

        static EntryResponse of(EntryDetail detail) {
            Entry entry = detail.entry();
            Map<String, Long> debits = new TreeMap<>();
            for (Line line : entry.lines()) {
                if (line.side() == Side.DEBIT) {
                    debits.merge(line.currency(), line.amount(), Math::addExact);
                }
            }
            return new EntryResponse(
                    entry.id(),
                    entry.kind(),
                    entry.description(),
                    entry.recordedAt(),
                    entry.recordedBy(),
                    Actors.kindOf(entry.recordedBy()),
                    entry.origin() == null
                            ? null
                            : new OriginResponse(
                                    entry.origin().type(), entry.origin().id()),
                    entry.reverses(),
                    entry.reversedBy(),
                    detail.reversible(),
                    debits.entrySet().stream()
                            .map(total -> new TotalResponse(total.getKey(), total.getValue()))
                            .toList(),
                    entry.lines().stream()
                            .map(line -> new LineResponse(
                                    line.number(),
                                    LineAccountResponse.of(
                                            line.accountId(), detail.accounts().get(line.accountId())),
                                    line.side(),
                                    line.amount(),
                                    line.currency()))
                            .toList(),
                    detail.sealNumber(),
                    tAccountsOf(List.of(entry), detail.accounts()),
                    checksOf(List.of(entry)));
        }
    }

    /** An entry as the list shows it, without its lines. */
    public record EntrySummaryResponse(
            @Schema(description = "The entry's identifier.") UUID id,

            @Schema(
                    description = "Why the entry exists. `manual`: recorded by hand through the API;"
                            + " `reversal`: undoes another entry; `hold_capture`: moves the money a hold set"
                            + " aside; `incoming_payment`: credits an incoming payment the simulated"
                            + " instant-payment rail settled; `payment_return`: gives back, through the rail,"
                            + " a payment that could not be applied, or what a returned payment was charged;"
                            + " `payout_request`: takes a payout's money out of its wallet into payouts in"
                            + " transit; `payout_cancellation`: gives back the money of a payout cancelled"
                            + " before any batch; `payout_settlement`: records that the simulated bank paid a"
                            + " payout, from the payout bank account; `payout_rejection`: gives back the"
                            + " money of a payout the bank rejected; `payout_return`: gives back, from the"
                            + " payout bank account, the money of a payout the bank returned after paying"
                            + " it; `reconciliation_adjustment`: settles a difference reconciliation found"
                            + " between the rail's clearing account and its settlement file.")
            EntryKind kind,

            @Schema(description = "What the entry records; a reversal recorded without one has the original's.")
            String description,

            @Schema(description = "When the entry was recorded; an entry has no other date.")
            Instant recordedAt,

            @Schema(
                    description = "Who recorded the entry: a person's or an API token's identifier, or"
                            + " `00000000-0000-0000-0000-000000000000` for the system.")
            UUID recordedBy,

            @Schema(
                    description = "What kind of actor recorded the entry. `person`: a person signed in;"
                            + " `token`: an API token of the organization; `system`: the system itself.")
            ActorKind recordedByKind,

            @Schema(description = "The operation the entry comes from; null for manual entries and reversals.")
            OriginResponse origin,

            @Schema(description = "The identifier of the entry this reversal undoes; null for any other kind.")
            UUID reverses,

            @Schema(description = "The identifier of the reversal that undoes this entry; null while it has none.")
            UUID reversedBy,

            @Schema(description = "How many lines the entry has, from 2 to 100.")
            int lineCount,

            @Schema(description = "What the entry moves, one total per currency, ordered by currency.")
            List<TotalResponse> totals,

            @Schema(description = "The number of the seal that holds the entry; null while it waits for a seal.")
            Long sealNumber) {

        static EntrySummaryResponse of(EntrySummary entry) {
            return new EntrySummaryResponse(
                    entry.id(),
                    entry.kind(),
                    entry.description(),
                    entry.recordedAt(),
                    entry.recordedBy(),
                    Actors.kindOf(entry.recordedBy()),
                    entry.origin() == null
                            ? null
                            : new OriginResponse(
                                    entry.origin().type(), entry.origin().id()),
                    entry.reverses(),
                    entry.reversedBy(),
                    entry.lineCount(),
                    entry.totals().stream()
                            .map(total -> new TotalResponse(total.currency(), total.amount()))
                            .toList(),
                    entry.sealNumber());
        }
    }

    /** {@code nextCursor} is null on the last page; pass it as {@code cursor} to get the next one. */
    public record EntryPageResponse(
            @Schema(description = "The page's entries, newest first.")
            List<EntrySummaryResponse> items,

            @Schema(description = "The cursor of the next page, passed back as `cursor`; null on the last page.")
            String nextCursor) {}
}
