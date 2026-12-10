package com.iamcesarcuellar.ledger.ledger.projection;

import com.iamcesarcuellar.ledger.accounts.AccountDirectory;
import com.iamcesarcuellar.ledger.accounts.AccountSummary;
import com.iamcesarcuellar.ledger.accounts.AccountsProblems;
import com.iamcesarcuellar.ledger.accounts.Balance;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.ledger.internal.BalanceService;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.Movement;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.State;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.Totals;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the API reads from the movements projection (ADR 79): an account's movements, newest first, each with the
 * account's balance after it; and the summary of a period. Every answer says how up to date the projection is for that
 * account: the projection only ever holds movements of committed entries, so when the debits and credits it holds for
 * the account equal the account's turnover in the ledger it shows every movement the ledger has; otherwise it is up to
 * date until the oldest line it still lacks. Both are read in one snapshot. Who may see entries may see movements.
 */
@Service
public class MovementQueries {

    /**
     * How up to date the projection is for the account: complete when it shows every movement the ledger had at
     * {@code checkedAt}; otherwise it shows every movement recorded before {@code upToDate}. {@code status} is ready or
     * rebuilding.
     */
    public record Freshness(String status, boolean complete, Instant upToDate, Instant checkedAt) {}

    /** A movement with the account's balance, on its normal side, after it. */
    public record MovementLine(Movement movement, long balanceAfter) {}

    /** A page of movements, the movement the next page starts after (null at the end), and the freshness. */
    public record MovementPage(
            AccountSummary account, List<MovementLine> items, Movement last, boolean more, Freshness projection) {}

    /** What moved an account in [from, to): its balance before, its debits and credits, and its balance at the end. */
    public record PeriodSummary(
            AccountSummary account,
            Instant from,
            Instant to,
            long openingBalance,
            long debits,
            long credits,
            long closingBalance,
            long movements,
            Freshness projection) {}

    private final MovementRepository movements;
    private final AccountDirectory directory;
    private final BalanceService balances;
    private final Clock clock;

    public MovementQueries(
            MovementRepository movements, AccountDirectory directory, BalanceService balances, Clock clock) {
        this.movements = movements;
        this.directory = directory;
        this.balances = balances;
        this.clock = clock;
    }

    /** One page of the account's movements, newest first, within [from, to) when given, after the cursor when given. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public MovementPage page(
            ActiveOrganization active,
            UUID accountId,
            Instant from,
            Instant to,
            UUID afterEntry,
            Integer afterLine,
            int limit) {
        active.require(Permission.ENTRIES_VIEW);
        AccountSummary account = postingAccount(active, accountId);
        CommonProblems.requirePeriod(from, to);
        String normal = account.type().normalSide().code();
        List<Movement> rows = movements.page(
                active.organizationId(),
                accountId,
                from == null ? null : Ids.lowestAt(from),
                to == null ? null : Ids.lowestAt(to),
                afterEntry,
                afterLine,
                limit + 1);
        boolean more = rows.size() > limit;
        List<Movement> page = more ? rows.subList(0, limit) : rows;
        List<MovementLine> items = new ArrayList<>(page.size());
        if (!page.isEmpty()) {
            Movement newest = page.getFirst();
            long balance = movements.balanceThrough(accountId, normal, newest.entryId(), newest.lineNumber());
            for (Movement movement : page) {
                items.add(new MovementLine(movement, balance));
                balance -= signed(movement, normal);
            }
        }
        return new MovementPage(
                account, items, more ? page.getLast() : null, more, freshness(active.organizationId(), account));
    }

    /** The summary of [from, to): from the account's first movement when {@code from} is null, until now when {@code to} is. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PeriodSummary summary(ActiveOrganization active, UUID accountId, Instant from, Instant to) {
        active.require(Permission.ENTRIES_VIEW);
        AccountSummary account = postingAccount(active, accountId);
        Instant until = to == null ? clock.instant() : to;
        if (to == null && from != null && !from.isBefore(until)) {
            // The request sent no end: the parameter at fault is the start it did send.
            throw CommonProblems.invalidParameter(
                    "from", "The period starts at or after the present, where it ends when no end is given.");
        }
        CommonProblems.requirePeriod(from, until);
        String normal = account.type().normalSide().code();
        UUID fromId = from == null ? null : Ids.lowestAt(from);
        UUID toId = Ids.lowestAt(until);
        long opening = fromId == null ? 0 : movements.balanceBefore(accountId, normal, fromId);
        Totals within = movements.totals(accountId, fromId, toId);
        long closing = "debit".equals(normal)
                ? opening + within.debits() - within.credits()
                : opening + within.credits() - within.debits();
        return new PeriodSummary(
                account,
                from,
                until,
                opening,
                within.debits(),
                within.credits(),
                closing,
                within.count(),
                freshness(active.organizationId(), account));
    }

    private Freshness freshness(UUID organizationId, AccountSummary account) {
        Instant checkedAt = clock.instant();
        State state = movements.state();
        Totals projected = movements.totals(account.id(), null, null);
        Balance ledger = balances.of(organizationId, List.of(account.id())).getOrDefault(account.id(), Balance.ZERO);
        boolean complete = projected.debits() == ledger.debits() && projected.credits() == ledger.credits();
        Instant upToDate =
                complete ? checkedAt : movements.oldestMissing(account.id()).orElse(checkedAt);
        return new Freshness(state.status(), complete, upToDate, checkedAt);
    }

    private AccountSummary postingAccount(ActiveOrganization active, UUID accountId) {
        AccountSummary account =
                directory.find(active.organizationId(), List.of(accountId)).get(accountId);
        if (account == null) {
            throw AccountsProblems.accountNotFound();
        }
        if (!account.isPosting()) {
            throw CommonProblems.invalidParameter(
                    "accountId", "Account " + account.code() + " is a group: movements belong to posting accounts.");
        }
        return account;
    }

    private static long signed(Movement movement, String normalSide) {
        return normalSide.equals(movement.side()) ? movement.amount() : -movement.amount();
    }
}
