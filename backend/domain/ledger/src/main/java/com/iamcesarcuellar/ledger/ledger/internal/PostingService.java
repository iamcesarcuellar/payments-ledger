package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.accounts.AccountDirectory;
import com.iamcesarcuellar.ledger.accounts.AccountSummary;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.problem.InvalidField;
import com.iamcesarcuellar.ledger.ledger.Entry;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Ledger;
import com.iamcesarcuellar.ledger.ledger.LedgerProblems;
import com.iamcesarcuellar.ledger.ledger.Line;
import com.iamcesarcuellar.ledger.ledger.Money;
import com.iamcesarcuellar.ledger.ledger.NewEntry;
import com.iamcesarcuellar.ledger.ledger.NewLine;
import com.iamcesarcuellar.ledger.ledger.Side;
import com.iamcesarcuellar.ledger.ledger.internal.EntryRepository.NumberedLine;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records journal entries: the {@link Ledger} entry point of every module, and the entry of each hold's
 * capture. One entry is a handful of short statements in the caller's transaction, in this order (ADR 44):
 *
 * <ol>
 *   <li>the request is checked on its own: line count, amounts, balance per currency;</li>
 *   <li>the balances that change in place (accounts that may not go negative) are locked exclusively,
 *       in account order, then the balances of closable accounts that only take deltas, key-shared;
 *       system accounts are never locked;</li>
 *   <li>the accounts are read as they are now, after the locks: posting, active, in the line's currency;</li>
 *   <li>the in-place balances are moved, one statement each, and the database refuses an available
 *       balance below zero; a capture releases its hold in the same statement as the line that takes the
 *       captured amount out of the held account;</li>
 *   <li>the entry and its lines are written, then the deltas of every other line, then one event per line in the
 *       outbox (ADR 71).</li>
 * </ol>
 *
 * The database checks the whole entry again when the transaction commits.
 */
@Service
public class PostingService implements Ledger {

    private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");
    /** The unique index that lets an entry be reversed once. */
    static final String REVERSED_ONCE = "entries_reversed_once";

    /** Where the lines of an entry, and each field of each line, are in the request that asked for it. */
    interface LinePointers {

        /** The list of lines as a whole. */
        String lines();

        /** A field of a line, such as amount; the line itself when the field is null. */
        String field(int index, String field);
    }

    /** What a capture releases, in the same move of the held account's balance as the line that takes the capture out of it. */
    record HeldRelease(UUID accountId, long amount) {}

    /** The lines of a manual entry or a reversal: #/lines/1/amount. */
    private static final LinePointers ENTRY_LINES = new LinePointers() {
        @Override
        public String lines() {
            return "#/lines";
        }

        @Override
        public String field(int index, String field) {
            return field == null ? "#/lines/" + index : "#/lines/" + index + "/" + field;
        }
    };

    private final EntryRepository entries;
    private final BalanceRepository balances;
    private final AccountDirectory directory;
    private final LedgerMetrics metrics;
    private final LedgerEvents events;
    private final ObservationRegistry observations;
    private final Clock clock;

    public PostingService(
            EntryRepository entries,
            BalanceRepository balances,
            AccountDirectory directory,
            LedgerMetrics metrics,
            LedgerEvents events,
            ObservationRegistry observations,
            Clock clock) {
        this.entries = entries;
        this.balances = balances;
        this.directory = directory;
        this.metrics = metrics;
        this.events = events;
        this.observations = observations;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Entry record(NewEntry entry) {
        if (entry.kind() == null || entry.kind() == EntryKind.REVERSAL || entry.kind() == EntryKind.HOLD_CAPTURE) {
            throw new IllegalArgumentException(
                    "Every entry has a kind; reversals are recorded with reverse() and captures with Holds.capture()");
        }
        String originType = entry.origin() == null ? null : entry.origin().type();
        if (!java.util.Objects.equals(entry.kind().originType(), originType)) {
            throw new IllegalArgumentException("Entries of kind " + entry.kind().code() + " come from "
                    + (entry.kind().originType() == null
                            ? "no operation"
                            : "an origin of type " + entry.kind().originType()));
        }
        return observed(entry.kind(), () -> post(entry, null, null, ENTRY_LINES, null));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Entry reverse(UUID organizationId, UUID entryId, UUID recordedBy, String description) {
        return observed(EntryKind.REVERSAL, () -> {
            Entry original = entries.find(organizationId, entryId).orElseThrow(LedgerProblems::entryNotFound);
            if (original.kind() == EntryKind.REVERSAL) {
                throw LedgerProblems.reversalNotReversible();
            }
            if (original.reversedBy() != null) {
                throw LedgerProblems.entryAlreadyReversed(original.reversedBy());
            }
            List<NewLine> mirrored = original.lines().stream()
                    .map(line -> new NewLine(line.accountId(), line.side().opposite(), line.amount(), line.currency()))
                    .toList();
            String text = description == null || description.isBlank() ? original.description() : description;
            try {
                return post(
                        new NewEntry(organizationId, EntryKind.REVERSAL, text, recordedBy, null, mirrored),
                        original.id(),
                        null,
                        ENTRY_LINES,
                        null);
            } catch (DuplicateKeyException refused) {
                // Reversed by another request at the same time; any other key is not this case (ADR 206).
                if (REVERSED_ONCE.equals(LedgerSql.refusedConstraint(refused))) {
                    throw LedgerProblems.entryAlreadyReversed(null);
                }
                throw refused;
            }
        });
    }

    /**
     * Records the entry of a hold's capture at {@code recordedAt}, the instant of the capture, and releases
     * the hold's whole amount from the held account in the same move of its balance. The holds engine calls
     * it inside its transaction, holding the hold's row; every balance of the entry is locked here, in
     * account order, before any of them moves (ADR 44).
     */
    Entry recordCapture(NewEntry entry, HeldRelease release, LinePointers pointers, Instant recordedAt) {
        if (entry.kind() != EntryKind.HOLD_CAPTURE || release == null || recordedAt == null) {
            throw new IllegalArgumentException("A capture is an entry of kind hold_capture that releases its hold");
        }
        return observed(EntryKind.HOLD_CAPTURE, () -> post(entry, null, release, pointers, recordedAt));
    }

    private Entry observed(EntryKind kind, Supplier<Entry> recording) {
        try {
            return Observation.createNotStarted("ledger.entries.record", observations)
                    .contextualName(
                            switch (kind) {
                                case REVERSAL -> "reverse entry";
                                case HOLD_CAPTURE -> "record capture entry";
                                default -> "record entry";
                            })
                    .lowCardinalityKeyValue("entry.kind", kind.code())
                    .observe(recording);
        } catch (ApiProblem refused) {
            metrics.rejected(refused.slug());
            throw refused;
        }
    }

    /**
     * Records the entry. {@code release} is the hold a capture releases, and {@code at} its instant; for
     * every other entry both are empty, and the entry takes the instant at which it holds its locks.
     */
    private Entry post(NewEntry request, UUID reverses, HeldRelease release, LinePointers pointers, Instant at) {
        String description = description(request.description());
        if (request.organizationId() == null || request.recordedBy() == null) {
            throw new IllegalArgumentException("An entry belongs to an organization and is recorded by someone");
        }
        List<NewLine> lines = request.lines();
        checkLines(lines, pointers);
        UUID organizationId = request.organizationId();
        Set<UUID> accountIds = new LinkedHashSet<>();
        lines.forEach(line -> accountIds.add(line.accountId()));

        BalanceRepository.PostingLocks locks = balances.lockForPosting(organizationId, accountIds);
        Map<UUID, AccountSummary> accounts = directory.find(organizationId, accountIds);
        checkAccounts(lines, accounts, pointers);

        Instant recordedAt = at != null ? at : clock.instant().truncatedTo(ChronoUnit.MILLIS);
        // Debits, credits and the change of what is held, per balance updated in place, in account order.
        Map<UUID, long[]> inPlace = new TreeMap<>();
        List<NumberedLine> numbered = new ArrayList<>(lines.size());
        List<NumberedLine> deltas = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            NewLine line = lines.get(index);
            NumberedLine numberedLine = new NumberedLine(index + 1, line);
            numbered.add(numberedLine);
            if (locks.inPlace().contains(line.accountId())) {
                long[] move = inPlace.computeIfAbsent(line.accountId(), id -> new long[3]);
                int side = line.side() == Side.DEBIT ? 0 : 1;
                move[side] = Math.addExact(move[side], line.amount());
            } else {
                deltas.add(numberedLine);
            }
        }
        if (release != null) {
            if (!locks.inPlace().contains(release.accountId())) {
                throw new IllegalStateException("A held account always may not go negative, so it is updated in place");
            }
            long[] move = inPlace.computeIfAbsent(release.accountId(), id -> new long[3]);
            move[2] = Math.subtractExact(move[2], release.amount());
        }
        inPlace.forEach((accountId, move) -> moveInPlace(accounts.get(accountId), move, recordedAt));

        UUID entryId = Ids.newId(recordedAt);
        entries.insertEntry(
                entryId,
                organizationId,
                request.kind(),
                description,
                lines.size(),
                recordedAt,
                request.recordedBy(),
                request.origin(),
                reverses);
        entries.insertLines(entryId, organizationId, lines.size(), numbered);
        try {
            entries.insertDeltas(entryId, deltas, recordedAt);
        } catch (DataIntegrityViolationException refused) {
            // The database checks the turnover of an account moved by deltas, which no entry locks (ADR 132).
            if ("balance_deltas_turnover_limit".equals(LedgerSql.refusedConstraint(refused))) {
                throw LedgerProblems.turnoverOutOfRange(UUID.fromString(LedgerSql.refusedDetail(refused)));
            }
            throw refused;
        }
        metrics.recorded(request.kind(), lines.size());

        List<Line> recorded = numbered.stream()
                .map(item -> new Line(
                        item.number(),
                        item.line().accountId(),
                        item.line().side(),
                        item.line().amount(),
                        item.line().currency()))
                .toList();
        Entry entry = new Entry(
                entryId,
                organizationId,
                request.kind(),
                description,
                recordedAt,
                request.recordedBy(),
                request.origin(),
                reverses,
                null,
                recorded);
        // One event per line, in this transaction and after the locks of the balances (ADR 71, 74).
        events.movements(entry);
        return entry;
    }

    /**
     * The database is the one that refuses an available balance below zero; this only names the account it
     * refused. After a refusal the transaction is aborted, so nothing more is read: the account is already known.
     */
    private void moveInPlace(AccountSummary account, long[] move, Instant now) {
        try {
            balances.addInPlace(account.id(), move[0], move[1], move[2], now);
        } catch (DataIntegrityViolationException refused) {
            String constraint = LedgerSql.refusedConstraint(refused);
            if ("balances_available_non_negative".equals(constraint)) {
                throw LedgerProblems.insufficientFunds(account.id(), account.code(), account.currency());
            }
            if ("balances_turnover_limit".equals(constraint)) {
                throw LedgerProblems.turnoverOutOfRange(account.id());
            }
            throw refused;
        }
    }

    private static String description(String description) {
        String text = description == null ? "" : description.strip();
        if (text.isEmpty() || text.length() > Money.MAX_DESCRIPTION_LENGTH) {
            throw CommonProblems.invalidRequest(List.of(new InvalidField(
                    "#/description",
                    "Size",
                    "A description has 1 to " + Money.MAX_DESCRIPTION_LENGTH + " characters.")));
        }
        return text;
    }

    /** Rules that need nothing but the request: count, amounts, currencies, and balance per currency. */
    private static void checkLines(List<NewLine> lines, LinePointers pointers) {
        if (lines.size() < Money.MIN_LINES) {
            throw LedgerProblems.tooFewLines();
        }
        if (lines.size() > Money.MAX_LINES) {
            throw LedgerProblems.tooManyLines();
        }
        Map<String, long[]> totals = new TreeMap<>();
        for (int index = 0; index < lines.size(); index++) {
            NewLine line = lines.get(index);
            if (line == null || line.accountId() == null || line.side() == null || line.currency() == null) {
                throw CommonProblems.invalidRequest(List.of(new InvalidField(
                        pointers.field(index, null),
                        "NotNull",
                        "A line names its account, side, amount and currency.")));
            }
            if (line.amount() < 1 || line.amount() > Money.MAX_AMOUNT) {
                throw LedgerProblems.amountOutOfRange(pointers.field(index, "amount"));
            }
            if (!CURRENCY.matcher(line.currency()).matches()) {
                throw CommonProblems.invalidRequest(List.of(new InvalidField(
                        pointers.field(index, "currency"),
                        "Pattern",
                        "A currency is a three-letter ISO 4217 code, such as COP.")));
            }
            long[] sides = totals.computeIfAbsent(line.currency(), currency -> new long[2]);
            int side = line.side() == Side.DEBIT ? 0 : 1;
            sides[side] = Math.addExact(sides[side], line.amount());
        }
        for (Map.Entry<String, long[]> total : totals.entrySet()) {
            long debits = total.getValue()[0];
            long credits = total.getValue()[1];
            if (debits != credits) {
                throw LedgerProblems.entryUnbalanced(total.getKey(), debits, credits);
            }
            if (debits > Money.MAX_AMOUNT) {
                throw LedgerProblems.amountOutOfRange(pointers.lines());
            }
        }
    }

    /** Rules about the accounts, read after the locks so that a status cannot change underneath. */
    private static void checkAccounts(List<NewLine> lines, Map<UUID, AccountSummary> accounts, LinePointers pointers) {
        for (int index = 0; index < lines.size(); index++) {
            NewLine line = lines.get(index);
            String pointer = pointers.field(index, "accountId");
            AccountSummary account = accounts.get(line.accountId());
            if (account == null) {
                throw LedgerProblems.unknownAccount(pointer, line.accountId());
            }
            if (!account.isPosting()) {
                throw LedgerProblems.notAPostingAccount(pointer, account.id(), account.code());
            }
            if (!account.isActive()) {
                throw LedgerProblems.accountClosed(pointer, account.id(), account.code());
            }
            if (!account.currency().equals(line.currency())) {
                throw LedgerProblems.currencyMismatch(
                        pointers.field(index, "currency"), account.id(), line.currency(), account.currency());
            }
        }
    }
}
