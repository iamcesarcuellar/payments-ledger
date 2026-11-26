package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.accounts.AccountDirectory;
import com.iamcesarcuellar.ledger.accounts.AccountSummary;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.problem.InvalidField;
import com.iamcesarcuellar.ledger.ledger.Entry;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.EntryOrigin;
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
import java.util.LinkedHashMap;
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
 * Records journal entries: the {@link Ledger} entry point of every module. One entry is a handful of
 * short statements in the caller's transaction, in this order (ADR 23):
 *
 * <ol>
 *   <li>the request is checked on its own: line count, amounts, balance per currency;</li>
 *   <li>the balances that change in place (accounts that may not go negative) are locked exclusively,
 *       in account order, then the balances of closable accounts that only take deltas, key-shared;
 *       system accounts are never locked;</li>
 *   <li>the accounts are read as they are now, after the locks: posting, active, in the line's currency;</li>
 *   <li>the in-place balances are moved, and the database refuses a negative result;</li>
 *   <li>the entry and its lines are written, then the deltas of every other line.</li>
 * </ol>
 *
 * The database checks the whole entry again when the transaction commits.
 */
@Service
public class PostingService implements Ledger {

    private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");

    private final EntryRepository entries;
    private final BalanceRepository balances;
    private final AccountDirectory directory;
    private final LedgerMetrics metrics;
    private final ObservationRegistry observations;
    private final Clock clock;

    public PostingService(EntryRepository entries, BalanceRepository balances, AccountDirectory directory,
            LedgerMetrics metrics, ObservationRegistry observations, Clock clock) {
        this.entries = entries;
        this.balances = balances;
        this.directory = directory;
        this.metrics = metrics;
        this.observations = observations;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Entry record(NewEntry entry) {
        if (entry.kind() == null || entry.kind() == EntryKind.REVERSAL) {
            throw new IllegalArgumentException("Reversals are recorded with reverse(), and every entry has a kind");
        }
        return observed(entry.kind(), () -> post(entry, null));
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
                return post(new NewEntry(organizationId, EntryKind.REVERSAL, text, recordedBy, null, mirrored), original.id());
            } catch (DuplicateKeyException reversedAtTheSameTime) {
                throw LedgerProblems.entryAlreadyReversed(null);
            }
        });
    }

    private Entry observed(EntryKind kind, Supplier<Entry> recording) {
        try {
            return Observation.createNotStarted("ledger.entries.record", observations)
                    .contextualName(kind == EntryKind.REVERSAL ? "reverse entry" : "record entry")
                    .lowCardinalityKeyValue("entry.kind", kind.code())
                    .observe(recording);
        } catch (ApiProblem refused) {
            metrics.rejected(refused.slug());
            throw refused;
        }
    }

    private Entry post(NewEntry request, UUID reverses) {
        String description = description(request.description());
        if (request.organizationId() == null || request.recordedBy() == null) {
            throw new IllegalArgumentException("An entry belongs to an organization and is recorded by someone");
        }
        List<NewLine> lines = request.lines();
        checkLines(lines);
        UUID organizationId = request.organizationId();
        Set<UUID> accountIds = new LinkedHashSet<>();
        lines.forEach(line -> accountIds.add(line.accountId()));

        BalanceRepository.PostingLocks locks = balances.lockForPosting(organizationId, accountIds);
        Map<UUID, AccountSummary> accounts = directory.find(organizationId, accountIds);
        checkAccounts(lines, accounts);

        Instant recordedAt = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        Map<UUID, long[]> inPlace = new LinkedHashMap<>();
        List<NumberedLine> numbered = new ArrayList<>(lines.size());
        List<NumberedLine> deltas = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            NewLine line = lines.get(index);
            NumberedLine numberedLine = new NumberedLine(index + 1, line);
            numbered.add(numberedLine);
            if (locks.inPlace().contains(line.accountId())) {
                long[] sides = inPlace.computeIfAbsent(line.accountId(), id -> new long[2]);
                int side = line.side() == Side.DEBIT ? 0 : 1;
                sides[side] = Math.addExact(sides[side], line.amount());
            } else {
                deltas.add(numberedLine);
            }
        }
        inPlace.forEach((accountId, sides) -> moveInPlace(accounts.get(accountId), sides[0], sides[1], recordedAt));

        UUID entryId = Ids.newId(recordedAt);
        entries.insertEntry(entryId, organizationId, request.kind(), description, lines.size(), recordedAt,
                request.recordedBy(), request.origin(), reverses);
        entries.insertLines(entryId, organizationId, lines.size(), numbered);
        entries.insertDeltas(entryId, deltas, recordedAt);
        metrics.recorded(request.kind(), lines.size());

        List<Line> recorded = numbered.stream().map(item -> new Line(item.number(), item.line().accountId(),
                item.line().side(), item.line().amount(), item.line().currency())).toList();
        EntryOrigin origin = request.origin();
        return new Entry(entryId, organizationId, request.kind(), description, recordedAt, request.recordedBy(), origin,
                reverses, null, recorded);
    }

    /**
     * The database is the one that refuses a negative balance; this only names the account it refused.
     * After a refusal the transaction is aborted, so nothing more is read: the account is already known.
     */
    private void moveInPlace(AccountSummary account, long debits, long credits, Instant now) {
        try {
            balances.addInPlace(account.id(), debits, credits, now);
        } catch (DataIntegrityViolationException refused) {
            String constraint = LedgerSql.refusedConstraint(refused);
            if ("balances_non_negative".equals(constraint)) {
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
            throw CommonProblems.invalidRequest(List.of(new InvalidField("#/description", "Size",
                    "A description has 1 to " + Money.MAX_DESCRIPTION_LENGTH + " characters.")));
        }
        return text;
    }

    /** Rules that need nothing but the request: count, amounts, currencies, and balance per currency. */
    private static void checkLines(List<NewLine> lines) {
        if (lines.size() < Money.MIN_LINES) {
            throw LedgerProblems.tooFewLines();
        }
        if (lines.size() > Money.MAX_LINES) {
            throw LedgerProblems.tooManyLines();
        }
        Map<String, long[]> totals = new TreeMap<>();
        for (int index = 0; index < lines.size(); index++) {
            NewLine line = lines.get(index);
            String pointer = "#/lines/" + index;
            if (line == null || line.accountId() == null || line.side() == null || line.currency() == null) {
                throw CommonProblems.invalidRequest(List.of(new InvalidField(pointer, "NotNull",
                        "A line names its account, side, amount and currency.")));
            }
            if (line.amount() < 1 || line.amount() > Money.MAX_AMOUNT) {
                throw LedgerProblems.amountOutOfRange(pointer + "/amount");
            }
            if (!CURRENCY.matcher(line.currency()).matches()) {
                throw CommonProblems.invalidRequest(List.of(new InvalidField(pointer + "/currency", "Pattern",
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
                throw LedgerProblems.amountOutOfRange("#/lines");
            }
        }
    }

    /** Rules about the accounts, read after the locks so that a status cannot change underneath. */
    private static void checkAccounts(List<NewLine> lines, Map<UUID, AccountSummary> accounts) {
        for (int index = 0; index < lines.size(); index++) {
            NewLine line = lines.get(index);
            String pointer = "#/lines/" + index;
            AccountSummary account = accounts.get(line.accountId());
            if (account == null) {
                throw LedgerProblems.unknownAccount(pointer + "/accountId", line.accountId());
            }
            if (!account.isPosting()) {
                throw LedgerProblems.notAPostingAccount(pointer + "/accountId", account.id(), account.code());
            }
            if (!account.isActive()) {
                throw LedgerProblems.accountClosed(pointer + "/accountId", account.id(), account.code());
            }
            if (!account.currency().equals(line.currency())) {
                throw LedgerProblems.currencyMismatch(pointer + "/currency", account.id(), line.currency(), account.currency());
            }
        }
    }
}
