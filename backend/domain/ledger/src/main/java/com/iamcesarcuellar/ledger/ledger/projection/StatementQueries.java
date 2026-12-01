package com.iamcesarcuellar.ledger.ledger.projection;

import com.iamcesarcuellar.ledger.accounts.AccountDirectory;
import com.iamcesarcuellar.ledger.accounts.AccountSummary;
import com.iamcesarcuellar.ledger.accounts.AccountsProblems;
import com.iamcesarcuellar.ledger.accounts.WalletDirectory;
import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.reports.Csv;
import com.iamcesarcuellar.ledger.common.reports.ReportLimits;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.ledger.LedgerProblems;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.Movement;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.State;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.Totals;
import java.io.OutputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * An account's statement for a period [from, to), read from the movements projection in one snapshot (ADR 104): the
 * balance before the period, every movement with the balance after it, oldest first, the period's debits and credits and
 * the balance at its end, on the account's normal side. The projection follows the ledger from behind, so the statement
 * says how far it is up to date: it is complete only when the period has ended (a margin after its end, as an entry
 * commits a moment after the instant it is numbered by) and the projection holds every line of the account recorded before
 * that end. A complete period always gives the same rows, and its CSV the same bytes: the CSV carries nothing that
 * changes with time or with a rename (codes, identifiers and amounts, not names).
 */
@Service
public class StatementQueries {

    /** The account a statement is of, and the wallet it belongs to when it does. */
    public record StatementAccount(AccountSummary account, UUID walletId) {}

    /**
     * How far the statement can be trusted: {@code complete} when the period has ended and the projection holds every
     * line of the account recorded before its end; otherwise {@code reason} says why not (period_not_ended or
     * projection_behind), and {@code upToDate} until when the projection holds every line.
     */
    public record Coverage(
            boolean complete, String reason, Instant upToDate, Instant checkedAt, String projectionStatus) {}

    /** One movement with the account's balance after it. */
    public record StatementLine(Movement movement, long balanceAfter) {}

    /** What the period added up to, read in the same snapshot as its movements. */
    public record Summary(long openingBalance, long debits, long credits, long closingBalance, long movements) {}

    /** A page of the statement: its account, period, summary and coverage, and some of its movements. */
    public record StatementPage(
            StatementAccount account,
            Instant from,
            Instant to,
            Summary summary,
            Coverage coverage,
            List<StatementLine> items,
            Movement last,
            boolean more) {}

    private final MovementRepository movements;
    private final StatementRepository statements;
    private final AccountDirectory accounts;
    private final WalletDirectory wallets;
    private final ReportLimits limits;
    private final Clock clock;

    public StatementQueries(
            MovementRepository movements,
            StatementRepository statements,
            AccountDirectory accounts,
            WalletDirectory wallets,
            ReportLimits limits,
            Clock clock) {
        this.movements = movements;
        this.statements = statements;
        this.accounts = accounts;
        this.wallets = wallets;
        this.limits = limits;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StatementPage page(
            ActiveOrganization active,
            UUID accountId,
            UUID walletId,
            Instant from,
            Instant to,
            UUID afterEntry,
            Integer afterLine,
            int limit) {
        active.require(Permission.REPORTS_VIEW);
        Instant now = clock.instant();
        Instant until = to == null ? now : to;
        limits.checkPeriod(from, until);
        StatementAccount account = account(active, accountId, walletId);
        String normal = account.account().type().normalSide().code();
        UUID fromId = Ids.lowestAt(from);
        UUID toId = Ids.lowestAt(until);
        Summary summary = summary(account.account().id(), normal, fromId, toId);
        List<Movement> rows = statements.page(account.account().id(), fromId, toId, afterEntry, afterLine, limit + 1);
        boolean more = rows.size() > limit;
        List<Movement> page = more ? rows.subList(0, limit) : rows;
        List<StatementLine> items = new ArrayList<>(page.size());
        if (!page.isEmpty()) {
            Movement first = page.getFirst();
            long balance =
                    statements.balanceBefore(account.account().id(), normal, first.entryId(), first.lineNumber());
            for (Movement movement : page) {
                balance += normal.equals(movement.side()) ? movement.amount() : -movement.amount();
                items.add(new StatementLine(movement, balance));
            }
        }
        return new StatementPage(
                account,
                from,
                until,
                summary,
                coverage(account.account().id(), until, now),
                items,
                more ? page.getLast() : null,
                more);
    }

    /** What the CSV of a statement reports when it is done: its rows, its bytes and whether the period was complete. */
    public record Written(long rows, long bytes, boolean complete) {}

    /**
     * Writes the whole statement as CSV into {@code out}, streamed, in one snapshot. Refused before anything is written
     * when the period or the number of rows is over the limits.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Written csv(
            ActiveOrganization active,
            UUID accountId,
            UUID walletId,
            Instant from,
            Instant to,
            java.util.function.Supplier<OutputStream> out) {
        active.require(Permission.REPORTS_VIEW);
        Instant now = clock.instant();
        Instant until = to == null ? now : to;
        limits.checkPeriod(from, until);
        StatementAccount statement = account(active, accountId, walletId);
        AccountSummary account = statement.account();
        String normal = account.type().normalSide().code();
        UUID fromId = Ids.lowestAt(from);
        UUID toId = Ids.lowestAt(until);
        Summary summary = summary(account.id(), normal, fromId, toId);
        limits.checkRows("statement", summary.movements() + 5);
        Coverage coverage = coverage(account.id(), until, now);
        Csv csv = new Csv(out.get());
        csv.row(
                "account_id",
                "account_code",
                "currency",
                "normal_side",
                "record",
                "instant",
                "entry_id",
                "line_number",
                "entry_kind",
                "origin_type",
                "origin_id",
                "reverses_entry_id",
                "debit",
                "credit",
                "balance");
        csv.row(
                account.id(),
                account.code(),
                account.currency(),
                normal,
                "opening",
                from,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                summary.openingBalance());
        long[] balance = {summary.openingBalance()};
        statements.stream(account.id(), fromId, toId, movement -> {
            balance[0] += normal.equals(movement.side()) ? movement.amount() : -movement.amount();
            csv.row(
                    account.id(),
                    account.code(),
                    account.currency(),
                    normal,
                    "movement",
                    movement.recordedAt(),
                    movement.entryId(),
                    movement.lineNumber(),
                    movement.entryKind(),
                    movement.originType(),
                    movement.originId(),
                    movement.reverses(),
                    "debit".equals(movement.side()) ? movement.amount() : null,
                    "credit".equals(movement.side()) ? movement.amount() : null,
                    balance[0]);
        });
        csv.row(
                account.id(),
                account.code(),
                account.currency(),
                normal,
                "totals",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                summary.debits(),
                summary.credits(),
                null);
        csv.row(
                account.id(),
                account.code(),
                account.currency(),
                normal,
                "closing",
                until,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                summary.closingBalance());
        if (coverage.complete()) {
            csv.row(
                    account.id(),
                    account.code(),
                    account.currency(),
                    normal,
                    "complete",
                    until,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);
        } else {
            csv.row(
                    account.id(),
                    account.code(),
                    account.currency(),
                    normal,
                    "incomplete",
                    coverage.upToDate(),
                    null,
                    null,
                    coverage.reason(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);
        }
        csv.flush();
        return new Written(csv.rows(), csv.bytes(), coverage.complete());
    }

    /** The account and period of a statement, for naming its file: checked as {@link #csv} checks them. */
    @Transactional(readOnly = true)
    public StatementAccount describe(ActiveOrganization active, UUID accountId, UUID walletId) {
        active.require(Permission.REPORTS_VIEW);
        return account(active, accountId, walletId);
    }

    private Summary summary(UUID accountId, String normal, UUID fromId, UUID toId) {
        long opening = movements.balanceBefore(accountId, normal, fromId);
        Totals within = movements.totals(accountId, fromId, toId);
        long closing = "debit".equals(normal)
                ? opening + within.debits() - within.credits()
                : opening + within.credits() - within.debits();
        return new Summary(opening, within.debits(), within.credits(), closing, within.count());
    }

    private Coverage coverage(UUID accountId, Instant to, Instant now) {
        State state = movements.state();
        Optional<Instant> missing = movements.oldestMissing(accountId);
        Instant settled = now.minus(limits.settleMargin());
        Instant upToDate = missing.filter(oldest -> oldest.isBefore(settled)).orElse(settled);
        if (to.isAfter(settled)) {
            return new Coverage(false, "period_not_ended", upToDate, now, state.status());
        }
        if (missing.isPresent() && missing.get().isBefore(to)) {
            return new Coverage(false, "projection_behind", upToDate, now, state.status());
        }
        return new Coverage(true, null, upToDate, now, state.status());
    }

    private StatementAccount account(ActiveOrganization active, UUID accountId, UUID walletId) {
        if ((accountId == null) == (walletId == null)) {
            throw LedgerProblems.statementAccountRequired();
        }
        UUID wallet = walletId;
        UUID id = accountId;
        if (walletId != null) {
            WalletSummary found =
                    wallets.find(active.organizationId(), walletId).orElseThrow(AccountsProblems::walletNotFound);
            id = found.accountId();
        }
        AccountSummary account =
                accounts.find(active.organizationId(), List.of(id)).get(id);
        if (account == null) {
            throw AccountsProblems.accountNotFound();
        }
        if (!account.isPosting()) {
            throw CommonProblems.invalidParameter(
                    "accountId", "Account " + account.code() + " is a group: a statement is of a posting account.");
        }
        return new StatementAccount(account, wallet != null ? wallet : account.walletId());
    }
}
