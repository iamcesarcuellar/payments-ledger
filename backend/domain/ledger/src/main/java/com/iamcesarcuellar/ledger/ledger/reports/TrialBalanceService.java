package com.iamcesarcuellar.ledger.ledger.reports;

import com.iamcesarcuellar.ledger.accounts.AccountDirectory;
import com.iamcesarcuellar.ledger.accounts.ChartAccount;
import com.iamcesarcuellar.ledger.accounts.NormalSide;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.reports.ReportLimits;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The trial balance of an organization in one currency for a period [from, to) (ADR 104), from the ledger itself, never
 * from the projection, read in one snapshot so that it balances even while entries are being recorded. For each posting
 * account: its balance at the start, its debits and credits in the period and its balance at the end, each balance on the
 * account's normal side (debit for assets and expenses, credit for liabilities, equity and income) and negative when it
 * is on the other side; subtotals for every group up to the five classes; and the totals. Three equalities hold, because
 * every entry balances in each currency and everything is read in one snapshot, and the report shows each with its
 * numbers: the period's debits equal its credits; the debit-side balances equal the credit-side balances at the start;
 * and at the end. A period that runs until now also compares each closing balance with the ledger's materialized
 * balance. An equality that does not hold is marked as such, never hidden: it would be a defect of the product. COP and
 * USD are never added together. This is a management report of this product, made with its example chart.
 */
@Service
public class TrialBalanceService {

    private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");

    /** One row: a posting account or a group's subtotal. {@code level} is 0 for the five classes. */
    public record Row(
            ChartAccount account,
            int level,
            NormalSide normalSide,
            long openingBalance,
            long debits,
            long credits,
            long closingBalance,
            Long ledgerBalance) {}

    /** One of the report's equalities, with both of its sides. */
    public record Check(String name, long left, long right, boolean holds) {}

    /** The whole report. {@code to} is null when the period runs until the snapshot, {@code asOf}. */
    public record TrialBalance(
            UUID organizationId,
            String currency,
            Instant from,
            Instant to,
            Instant asOf,
            List<Row> rows,
            long totalDebits,
            long totalCredits,
            long openingDebitBalances,
            long openingCreditBalances,
            long closingDebitBalances,
            long closingCreditBalances,
            List<Check> checks,
            boolean balanced) {}

    private record Figures(
            long openingDebits,
            long openingCredits,
            long periodDebits,
            long periodCredits,
            Long ledgerDebits,
            Long ledgerCredits) {}

    private final JdbcClient jdbc;
    private final AccountDirectory accounts;
    private final ReportLimits limits;
    private final Clock clock;

    public TrialBalanceService(JdbcClient jdbc, AccountDirectory accounts, ReportLimits limits, Clock clock) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.limits = limits;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public TrialBalance read(ActiveOrganization active, String typed, Instant from, Instant to) {
        active.require(Permission.REPORTS_VIEW);
        // Read as a hold reads it: the spaces around it dropped, in capitals.
        String currency = typed == null ? null : typed.strip().toUpperCase(Locale.ROOT);
        if (currency == null || !CURRENCY.matcher(currency).matches()) {
            throw CommonProblems.invalidParameter(
                    "currency", "A trial balance is of one currency, such as COP or USD.");
        }
        Instant asOf = clock.instant();
        limits.checkPeriod(from, to == null ? asOf : to);
        List<ChartAccount> chart = accounts.chart(active.organizationId(), currency);
        limits.checkRows("trial balance", chart.size() + 8L);
        Map<UUID, Figures> figures =
                figures(active.organizationId(), currency, Ids.lowestAt(from), to == null ? null : Ids.lowestAt(to));

        Map<UUID, ChartAccount> byId = new HashMap<>();
        chart.forEach(account -> byId.put(account.id(), account));
        Map<UUID, long[]> sums = new LinkedHashMap<>();
        long totalDebits = 0;
        long totalCredits = 0;
        long openingDebitSide = 0;
        long openingCreditSide = 0;
        long closingDebitSide = 0;
        long closingCreditSide = 0;
        int ledgerMismatches = 0;
        Map<UUID, Row> postingRows = new HashMap<>();
        for (ChartAccount account : chart) {
            if (!account.isPosting()) {
                continue;
            }
            NormalSide normal = account.type().normalSide();
            Figures f = figures.getOrDefault(
                    account.id(), new Figures(0, 0, 0, 0, to == null ? 0L : null, to == null ? 0L : null));
            long opening = onNormalSide(normal, f.openingDebits(), f.openingCredits());
            long closing =
                    onNormalSide(normal, f.openingDebits() + f.periodDebits(), f.openingCredits() + f.periodCredits());
            Long ledger = f.ledgerDebits() == null ? null : onNormalSide(normal, f.ledgerDebits(), f.ledgerCredits());
            if (ledger != null && ledger != closing) {
                ledgerMismatches++;
            }
            postingRows.put(
                    account.id(),
                    new Row(account, 0, normal, opening, f.periodDebits(), f.periodCredits(), closing, ledger));
            totalDebits += f.periodDebits();
            totalCredits += f.periodCredits();
            if (normal == NormalSide.DEBIT) {
                openingDebitSide += opening;
                closingDebitSide += closing;
            } else {
                openingCreditSide += opening;
                closingCreditSide += closing;
            }
            // Every group above the account adds it to its subtotal: a child always has its parent's class.
            UUID parent = account.parentId();
            while (parent != null && byId.containsKey(parent)) {
                long[] sum = sums.computeIfAbsent(parent, id -> new long[4]);
                sum[0] += opening;
                sum[1] += f.periodDebits();
                sum[2] += f.periodCredits();
                sum[3] += closing;
                parent = byId.get(parent).parentId();
            }
        }

        List<Row> rows = new ArrayList<>(chart.size());
        for (ChartAccount account : chart) {
            int level = level(account, byId);
            if (account.isPosting()) {
                Row row = postingRows.get(account.id());
                rows.add(new Row(
                        account,
                        level,
                        row.normalSide(),
                        row.openingBalance(),
                        row.debits(),
                        row.credits(),
                        row.closingBalance(),
                        row.ledgerBalance()));
            } else if (sums.containsKey(account.id())) {
                long[] sum = sums.get(account.id());
                rows.add(new Row(account, level, account.type().normalSide(), sum[0], sum[1], sum[2], sum[3], null));
            }
        }
        List<Check> checks = new ArrayList<>();
        checks.add(new Check("period_debits_equal_credits", totalDebits, totalCredits, totalDebits == totalCredits));
        checks.add(new Check(
                "opening_debit_balances_equal_credit_balances",
                openingDebitSide,
                openingCreditSide,
                openingDebitSide == openingCreditSide));
        checks.add(new Check(
                "closing_debit_balances_equal_credit_balances",
                closingDebitSide,
                closingCreditSide,
                closingDebitSide == closingCreditSide));
        if (to == null) {
            long postings = postingRows.size();
            checks.add(new Check(
                    "closing_balances_equal_ledger_balances",
                    postings - ledgerMismatches,
                    postings,
                    ledgerMismatches == 0));
        }
        boolean balanced = checks.stream().allMatch(Check::holds);
        return new TrialBalance(
                active.organizationId(),
                currency,
                from,
                to,
                asOf,
                rows,
                totalDebits,
                totalCredits,
                openingDebitSide,
                openingCreditSide,
                closingDebitSide,
                closingCreditSide,
                checks,
                balanced);
    }

    /**
     * Each account's debits and credits before the period and within it, in one statement over the ledger's lines, and,
     * when the period runs until now, its materialized balance with the deltas still pending: both read in the snapshot.
     */
    private Map<UUID, Figures> figures(UUID organizationId, String currency, UUID fromId, UUID toId) {
        Map<UUID, Figures> figures = new HashMap<>();
        jdbc.sql("""
                        WITH lines AS (
                            SELECT l.account_id,
                                   coalesce(sum(l.amount) FILTER (WHERE l.side = 'debit' AND l.entry_id < :fromId), 0) AS od,
                                   coalesce(sum(l.amount) FILTER (WHERE l.side = 'credit' AND l.entry_id < :fromId), 0) AS oc,
                                   coalesce(sum(l.amount) FILTER (WHERE l.side = 'debit' AND l.entry_id >= :fromId), 0) AS pd,
                                   coalesce(sum(l.amount) FILTER (WHERE l.side = 'credit' AND l.entry_id >= :fromId), 0) AS pc
                            FROM ledger.entry_lines l
                            WHERE l.organization_id = :organizationId AND l.currency = :currency
                                AND (CAST(:toId AS uuid) IS NULL OR l.entry_id < CAST(:toId AS uuid))
                            GROUP BY l.account_id),
                        pending AS (
                            SELECT d.account_id,
                                   coalesce(sum(d.amount) FILTER (WHERE d.side = 'debit'), 0) AS dd,
                                   coalesce(sum(d.amount) FILTER (WHERE d.side = 'credit'), 0) AS dc
                            FROM ledger.balance_deltas d
                            JOIN ledger.balances b ON b.account_id = d.account_id
                            WHERE b.organization_id = :organizationId AND b.currency = :currency
                            GROUP BY d.account_id)
                        SELECT b.account_id, coalesce(lines.od, 0) AS od, coalesce(lines.oc, 0) AS oc,
                               coalesce(lines.pd, 0) AS pd, coalesce(lines.pc, 0) AS pc,
                               b.debits + coalesce(pending.dd, 0) AS ledger_debits,
                               b.credits + coalesce(pending.dc, 0) AS ledger_credits
                        FROM ledger.balances b
                        LEFT JOIN lines ON lines.account_id = b.account_id
                        LEFT JOIN pending ON pending.account_id = b.account_id
                        WHERE b.organization_id = :organizationId AND b.currency = :currency""")
                .param("fromId", fromId)
                .param("toId", toId, Types.OTHER)
                .param("organizationId", organizationId)
                .param("currency", currency)
                .query((rs, row) -> {
                    figures.put(
                            rs.getObject("account_id", UUID.class),
                            new Figures(
                                    rs.getLong("od"),
                                    rs.getLong("oc"),
                                    rs.getLong("pd"),
                                    rs.getLong("pc"),
                                    toId == null ? rs.getLong("ledger_debits") : null,
                                    toId == null ? rs.getLong("ledger_credits") : null));
                    return null;
                })
                .list();
        return figures;
    }

    private static long onNormalSide(NormalSide normal, long debits, long credits) {
        return normal == NormalSide.DEBIT ? debits - credits : credits - debits;
    }

    private static int level(ChartAccount account, Map<UUID, ChartAccount> byId) {
        int level = 0;
        UUID parent = account.parentId();
        while (parent != null && byId.containsKey(parent)) {
            level++;
            parent = byId.get(parent).parentId();
        }
        return level;
    }
}
