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
    public record TotalResponse(String currency, long amount) {}

    /** The operation an entry comes from; manual entries and reversals have none. */
    public record OriginResponse(String type, UUID id) {}

    /** The account of a line, named as the chart names it; system accounts also carry their purpose. */
    public record LineAccountResponse(UUID id, String code, String name, AccountOrigin origin, AccountPurpose purpose) {

        static LineAccountResponse of(UUID accountId, AccountSummary account) {
            return account == null
                    ? new LineAccountResponse(accountId, null, null, null, null)
                    : new LineAccountResponse(
                            account.id(), account.code(), account.name(), account.origin(), account.purpose());
        }
    }

    public record LineResponse(int number, LineAccountResponse account, Side side, long amount, String currency) {}

    /** One line in a T account: the entry and the line it is, and its amount. */
    public record TLineResponse(UUID entryId, int number, long amount) {}

    /**
     * An account as a T (ADR 118): debits on the left, credits on the right, the total of each side, the account's normal
     * side (debit for assets and expenses, credit for the rest), and what the lines do to its balance on that side:
     * {@code change} (positive when it grows) and {@code effect}, increase, decrease or none.
     */
    public record TAccountResponse(
            LineAccountResponse account,
            String currency,
            AccountType type,
            NormalSide normalSide,
            List<TLineResponse> debits,
            List<TLineResponse> credits,
            long totalDebits,
            long totalCredits,
            long change,
            String effect) {}

    /** In one currency, the debits equal the credits. */
    public record BalanceCheckResponse(String currency, long debits, long credits, boolean balanced) {}

    /**
     * The trail of one or several operations (ADR 118): their entries in the order they were recorded, each with its T
     * accounts, the net effect of all of them on every account they touch, and the check of debits and credits per currency.
     */
    public record TrailResponse(
            List<EntryResponse> entries, List<TAccountResponse> netEffect, List<BalanceCheckResponse> checks) {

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
            UUID id,
            EntryKind kind,
            String description,
            Instant recordedAt,
            UUID recordedBy,
            ActorKind recordedByKind,
            OriginResponse origin,
            UUID reverses,
            UUID reversedBy,
            boolean reversible,
            List<TotalResponse> totals,
            List<LineResponse> lines,
            Long sealNumber,
            List<TAccountResponse> tAccounts,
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
            UUID id,
            EntryKind kind,
            String description,
            Instant recordedAt,
            UUID recordedBy,
            ActorKind recordedByKind,
            OriginResponse origin,
            UUID reverses,
            UUID reversedBy,
            int lineCount,
            List<TotalResponse> totals,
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

    /** {@code nextCursor} is absent on the last page; pass it as {@code cursor} to get the next one. */
    public record EntryPageResponse(List<EntrySummaryResponse> items, String nextCursor) {}
}
