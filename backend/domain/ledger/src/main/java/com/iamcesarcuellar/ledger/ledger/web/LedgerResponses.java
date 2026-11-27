package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.accounts.AccountOrigin;
import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountSummary;
import com.iamcesarcuellar.ledger.ledger.Entry;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Line;
import com.iamcesarcuellar.ledger.ledger.Side;
import com.iamcesarcuellar.ledger.ledger.internal.EntryService.EntryDetail;
import com.iamcesarcuellar.ledger.ledger.internal.EntrySummary;
import com.iamcesarcuellar.ledger.common.ids.ActorKind;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** Response bodies of the ledger endpoints. Amounts are integers of each currency's minor unit. */
public final class LedgerResponses {

    private LedgerResponses() {
    }

    /** What an entry moves in one currency: its debits, which equal its credits. */
    public record TotalResponse(String currency, long amount) {
    }

    /** The operation an entry comes from; manual entries and reversals have none. */
    public record OriginResponse(String type, UUID id) {
    }

    /** The account of a line, named as the chart names it; system accounts also carry their purpose. */
    public record LineAccountResponse(UUID id, String code, String name, AccountOrigin origin, AccountPurpose purpose) {

        static LineAccountResponse of(UUID accountId, AccountSummary account) {
            return account == null ? new LineAccountResponse(accountId, null, null, null, null)
                    : new LineAccountResponse(account.id(), account.code(), account.name(), account.origin(), account.purpose());
        }
    }

    public record LineResponse(int number, LineAccountResponse account, Side side, long amount, String currency) {
    }

    /**
     * A journal entry with its lines. {@code reverses} names the entry a reversal undoes, and
     * {@code reversedBy} the reversal of an entry that has one. {@code recordedAt} is the instant the
     * server recorded it, its only date. {@code reversible} says whether the API reverses it by hand: not for a
     * reversal, an entry reversed already, or an entry an operation recorded (a payment's, a return's, the capture
     * of a hold that comes from an operation), which only its operation undoes.
     */
    public record EntryResponse(UUID id, EntryKind kind, String description, Instant recordedAt, UUID recordedBy,
            ActorKind recordedByKind,
            OriginResponse origin, UUID reverses, UUID reversedBy, boolean reversible, List<TotalResponse> totals,
            List<LineResponse> lines) {

        static EntryResponse of(EntryDetail detail) {
            Entry entry = detail.entry();
            Map<String, Long> debits = new TreeMap<>();
            for (Line line : entry.lines()) {
                if (line.side() == Side.DEBIT) {
                    debits.merge(line.currency(), line.amount(), Math::addExact);
                }
            }
            return new EntryResponse(entry.id(), entry.kind(), entry.description(), entry.recordedAt(), entry.recordedBy(),
                    Actors.kindOf(entry.recordedBy()),
                    entry.origin() == null ? null : new OriginResponse(entry.origin().type(), entry.origin().id()),
                    entry.reverses(), entry.reversedBy(), detail.reversible(),
                    debits.entrySet().stream().map(total -> new TotalResponse(total.getKey(), total.getValue())).toList(),
                    entry.lines().stream().map(line -> new LineResponse(line.number(),
                            LineAccountResponse.of(line.accountId(), detail.accounts().get(line.accountId())),
                            line.side(), line.amount(), line.currency())).toList());
        }
    }

    /** An entry as the list shows it, without its lines. */
    public record EntrySummaryResponse(UUID id, EntryKind kind, String description, Instant recordedAt, UUID recordedBy,
            ActorKind recordedByKind,
            OriginResponse origin, UUID reverses, UUID reversedBy, int lineCount, List<TotalResponse> totals) {

        static EntrySummaryResponse of(EntrySummary entry) {
            return new EntrySummaryResponse(entry.id(), entry.kind(), entry.description(), entry.recordedAt(),
                    entry.recordedBy(), Actors.kindOf(entry.recordedBy()),
                    entry.origin() == null ? null : new OriginResponse(entry.origin().type(), entry.origin().id()),
                    entry.reverses(), entry.reversedBy(), entry.lineCount(),
                    entry.totals().stream().map(total -> new TotalResponse(total.currency(), total.amount())).toList());
        }
    }

    /** {@code nextCursor} is absent on the last page; pass it as {@code cursor} to get the next one. */
    public record EntryPageResponse(List<EntrySummaryResponse> items, String nextCursor) {
    }
}
