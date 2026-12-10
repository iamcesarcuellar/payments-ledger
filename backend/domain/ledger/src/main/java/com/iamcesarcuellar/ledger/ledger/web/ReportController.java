package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.accounts.AccountKind;
import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountType;
import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.reports.Csv;
import com.iamcesarcuellar.ledger.common.reports.ReportMetrics;
import com.iamcesarcuellar.ledger.common.web.Downloads;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.Movement;
import com.iamcesarcuellar.ledger.ledger.projection.StatementQueries;
import com.iamcesarcuellar.ledger.ledger.projection.StatementQueries.Coverage;
import com.iamcesarcuellar.ledger.ledger.projection.StatementQueries.StatementAccount;
import com.iamcesarcuellar.ledger.ledger.projection.StatementQueries.StatementPage;
import com.iamcesarcuellar.ledger.ledger.projection.StatementQueries.Written;
import com.iamcesarcuellar.ledger.ledger.reports.TrialBalanceService;
import com.iamcesarcuellar.ledger.ledger.reports.TrialBalanceService.Check;
import com.iamcesarcuellar.ledger.ledger.reports.TrialBalanceService.Row;
import com.iamcesarcuellar.ledger.ledger.reports.TrialBalanceService.TrialBalance;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The ledger's reports (ADR 104, 110): an account's or a wallet's statement, from the movements projection, and the trial
 * balance, from the ledger in one snapshot. JSON to read, CSV to download (the statement's streamed whole). They are
 * management reports of this product, made with its example chart: not financial statements, not certificates, and not
 * reports for any authority. Periods are [from, to), ISO 8601 instants; amounts are integers of the currency's minor unit.
 */
@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    private static final int MAX_LIMIT = 200;

    /** One movement of a statement, with the account's balance on its normal side after it. */
    public record StatementLineResponse(
            @Schema(description = "The identifier of the entry the line belongs to.")
            UUID entryId,

            @Schema(description = "The line's number within its entry, from 1.")
            int lineNumber,

            @Schema(
                    description = "The entry's kind. `manual`: recorded by hand through the API; `reversal`: "
                            + "undoes another entry; `hold_capture`: moves what a hold set aside; "
                            + "`incoming_payment`: credits a payment the simulated instant-payment rail "
                            + "settled; `payment_return`: gives a payment back through the rail, or what a "
                            + "returned payment was charged; `payout_request`: takes a payout out of its "
                            + "wallet; `payout_cancellation`: gives back a payout cancelled before any batch; "
                            + "`payout_settlement`: settles a payout the simulated bank paid; "
                            + "`payout_rejection`: gives back a payout the bank rejected; `payout_return`: "
                            + "gives back a payout the bank returned after paying it; "
                            + "`reconciliation_adjustment`: settles a difference that reconciliation found.",
                    allowableValues = {
                        "manual",
                        "reversal",
                        "hold_capture",
                        "incoming_payment",
                        "payment_return",
                        "payout_request",
                        "payout_cancellation",
                        "payout_settlement",
                        "payout_rejection",
                        "payout_return",
                        "reconciliation_adjustment"
                    })
            String entryKind,

            @Schema(
                    description = "What the entry comes from: type `hold` for a capture, `incoming_payment`, "
                            + "`payment_return`, `payout` or `reconciliation_resolution`. Null for a manual "
                            + "entry and a reversal.")
            MovementController.OriginResponse origin,

            @Schema(description = "The identifier of the entry this one reverses; null unless the entry is a reversal.")
            UUID reverses,

            @Schema(
                    description = "The line's side. `debit`: it debits the account; `credit`: it credits the "
                            + "account. A line on the account's normal side raises its balance; one on the "
                            + "other side lowers it.",
                    allowableValues = {"debit", "credit"})
            String side,

            @Schema(description = "The line's amount, in the minor unit of its currency.")
            long amount,

            @Schema(description = "When the entry was recorded.")
            Instant recordedAt,

            @Schema(
                    description = "The account's balance after this line, on its normal side, in the minor "
                            + "unit of its currency.")
            long balanceAfter) {}

    /** One of a report's equalities, with both of its sides: {@code holds} says whether they are equal. */
    public record CheckResponse(
            @Schema(
                    description = "The equality. `opening_plus_movements_equals_closing`, in a statement: the "
                            + "opening balance, plus what raised it, minus what lowered it, gives the closing "
                            + "balance. In a trial balance: `period_debits_equal_credits`: the period's debits "
                            + "equal its credits; `opening_debit_balances_equal_credit_balances`: at the "
                            + "start, the balances of debit-side accounts add up to those of credit-side "
                            + "accounts; `closing_debit_balances_equal_credit_balances`: the same at the end; "
                            + "`closing_balances_equal_ledger_balances`, only when the period runs until now: "
                            + "each posting account's closing balance equals its ledger balance.",
                    allowableValues = {
                        "opening_plus_movements_equals_closing",
                        "period_debits_equal_credits",
                        "opening_debit_balances_equal_credit_balances",
                        "closing_debit_balances_equal_credit_balances",
                        "closing_balances_equal_ledger_balances"
                    })
            String name,

            @Schema(
                    description = "The left side, in the minor unit of the currency; for "
                            + "`closing_balances_equal_ledger_balances`, how many posting accounts match.")
            long left,

            @Schema(
                    description = "The right side, in the minor unit of the currency; for "
                            + "`closing_balances_equal_ledger_balances`, how many posting accounts there are.")
            long right,

            @Schema(description = "Whether both sides are equal.")
            boolean holds) {}

    /**
     * How far the statement can be trusted. {@code complete} only when the period has ended and the projection holds every
     * line of the account recorded before its end; otherwise {@code reason} (period_not_ended or projection_behind) and
     * {@code upToDate}, until when it holds every line.
     */
    public record CoverageResponse(
            @Schema(
                    description = "Whether the statement is complete: the period ended at least a margin ago "
                            + "(5 seconds unless configured otherwise), and the projection holds every line of "
                            + "the account recorded before its end.")
            boolean complete,

            @Schema(
                    description = "Why the statement is not complete; null when it is. `period_not_ended`: the "
                            + "period ends later than now minus the margin; `projection_behind`: the "
                            + "projection still lacks a line of the account recorded before the end.",
                    allowableValues = {"period_not_ended", "projection_behind"})
            String reason,

            @Schema(
                    description = "Until when the projection holds every line of the account: when the oldest "
                            + "line it lacks was recorded, or now minus the margin when it lacks none older.")
            Instant upToDate,

            @Schema(description = "When the coverage was checked.")
            Instant checkedAt,

            @Schema(
                    description = "The state of the movements projection. `ready`: no rebuild runs; "
                            + "`rebuilding`: it is being rebuilt from the start of its topic.",
                    allowableValues = {"ready", "rebuilding"})
            String projectionStatus) {

        static CoverageResponse of(Coverage coverage) {
            return new CoverageResponse(
                    coverage.complete(),
                    coverage.reason(),
                    coverage.upToDate(),
                    coverage.checkedAt(),
                    coverage.projectionStatus());
        }
    }

    /**
     * A page of an account's statement: the period's balances and totals, its equality (opening, plus what grows the
     * balance, minus what lowers it, gives the closing), its coverage, and its movements oldest first.
     */
    public record StatementResponse(
            @Schema(description = "The account's identifier.")
            UUID accountId,

            @Schema(description = "The account's code in the chart of accounts.")
            String accountCode,

            @Schema(description = "The account's name in the chart of accounts.")
            String accountName,

            @Schema(description = "The wallet's identifier when the account is a wallet's; null otherwise.")
            UUID walletId,

            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(
                    description = "The side that raises the account's balance. `debit`: for assets and "
                            + "expenses; `credit`: for liabilities, equity and income.",
                    allowableValues = {"debit", "credit"})
            String normalSide,

            @Schema(description = "The start of the period, included.")
            Instant from,

            @Schema(
                    description = "The end of the period, excluded: the `to` asked for, or the instant of the "
                            + "request when it was left out.")
            Instant to,

            @Schema(
                    description = "The balance before the period, on the account's normal side, in the minor "
                            + "unit of its currency.")
            long openingBalance,

            @Schema(
                    description = "What the account's debit lines of the period add up to, in the minor unit "
                            + "of its currency.")
            long debits,

            @Schema(
                    description = "What the account's credit lines of the period add up to, in the minor unit "
                            + "of its currency.")
            long credits,

            @Schema(
                    description = "The balance at the end of the period, on the account's normal side, in the "
                            + "minor unit of its currency.")
            long closingBalance,

            @Schema(description = "How many lines of the account the whole period holds, on every page together.")
            long movements,

            @Schema(
                    description = "The period's equality, `opening_plus_movements_equals_closing`: the opening "
                            + "balance, plus what raised it, minus what lowered it, gives the closing balance. The"
                            + " closing balance is computed that way, so the equality always holds: it shows the"
                            + " arithmetic. The balances are checked against the ledger by the trial balance's"
                            + " `closing_balances_equal_ledger_balances`.")
            CheckResponse check,

            @Schema(description = "How far the movements projection covers the period.")
            CoverageResponse coverage,

            @Schema(description = "The page's movements, oldest first, each with the balance after it.")
            List<StatementLineResponse> items,

            @Schema(description = "The cursor of the next page, passed back as `cursor`; null on the last page.")
            String nextCursor) {}

    /** One row of the trial balance: a posting account, or the subtotal of a group (the five classes at level 0). */
    public record TrialBalanceRowResponse(
            @Schema(description = "The account's identifier.")
            UUID accountId,

            @Schema(description = "The account's code in the chart of accounts.")
            String code,

            @Schema(description = "The account's name in the chart of accounts.")
            String name,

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
            AccountPurpose purpose,

            @Schema(
                    description = "The account's class. `asset`: what the organization owns or is owed; "
                            + "`liability`: what it owes; `equity`: the owners' stake; `income`: what it "
                            + "earns; `expense`: what it spends.")
            AccountType type,

            @Schema(
                    description = "What the row is. `group`: the subtotal of the posting accounts under a "
                            + "group; `posting`: an account that receives entries.")
            AccountKind kind,

            @Schema(
                    description = "How deep the account hangs in the chart: 0 for the five classes, 1 for the "
                            + "accounts right under them, and so on.")
            int level,

            @Schema(description = "The identifier of the group the account hangs from; null for the five classes.")
            UUID parentId,

            @Schema(description = "The wallet's identifier when the account is a wallet's; null otherwise.")
            UUID walletId,

            @Schema(
                    description = "The side that raises the account's balance. `debit`: for assets and "
                            + "expenses; `credit`: for liabilities, equity and income.",
                    allowableValues = {"debit", "credit"})
            String normalSide,

            @Schema(
                    description = "The balance at the start of the period, on the account's normal side and "
                            + "negative on the other, in the minor unit of its currency. A group's is the sum "
                            + "of its posting accounts'.")
            long openingBalance,

            @Schema(
                    description = "The debits of the period, in the minor unit of its currency. A group's are "
                            + "the sum of its posting accounts'.")
            long debits,

            @Schema(
                    description = "The credits of the period, in the minor unit of its currency. A group's are "
                            + "the sum of its posting accounts'.")
            long credits,

            @Schema(
                    description = "The balance at the end of the period, on the account's normal side and "
                            + "negative on the other, in the minor unit of its currency. A group's is the sum "
                            + "of its posting accounts'.")
            long closingBalance,

            @Schema(
                    description = "The account's ledger balance in the same snapshot, on its normal side, in "
                            + "the minor unit of its currency: its kept balance with the changes still "
                            + "pending. Only for a posting account when the period runs until now; null "
                            + "otherwise.")
            Long ledgerBalance) {

        static TrialBalanceRowResponse of(Row row) {
            return new TrialBalanceRowResponse(
                    row.account().id(),
                    row.account().code(),
                    row.account().name(),
                    row.account().purpose(),
                    row.account().type(),
                    row.account().kind(),
                    row.level(),
                    row.account().parentId(),
                    row.account().walletId(),
                    row.normalSide().code(),
                    row.openingBalance(),
                    row.debits(),
                    row.credits(),
                    row.closingBalance(),
                    row.ledgerBalance());
        }
    }

    /**
     * The trial balance of one currency for [from, to); {@code to} is absent when it runs until {@code asOf}, and each
     * posting account then carries its {@code ledgerBalance} too. {@code checks} are its equalities with their numbers;
     * {@code balanced} is false when any does not hold, which would be a defect of the product.
     */
    public record TrialBalanceResponse(
            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(description = "The start of the period, included.")
            Instant from,

            @Schema(description = "The end of the period, excluded; null when the period runs until `asOf`.")
            Instant to,

            @Schema(description = "When the report's snapshot was taken.")
            Instant asOf,

            @Schema(
                    description = "The rows, by account code: every posting account of the currency, open or "
                            + "closed, and the subtotal of each group that has one of them under it.")
            List<TrialBalanceRowResponse> rows,

            @Schema(description = "The period's debits of every posting account, in the minor unit of its currency.")
            long totalDebits,

            @Schema(description = "The period's credits of every posting account, in the minor unit of its currency.")
            long totalCredits,

            @Schema(
                    description = "The sum of the opening balances of the posting accounts whose normal side "
                            + "is debit (assets and expenses), in the minor unit of its currency.")
            long openingDebitBalances,

            @Schema(
                    description = "The sum of the opening balances of the posting accounts whose normal side "
                            + "is credit (liabilities, equity and income), in the minor unit of its currency.")
            long openingCreditBalances,

            @Schema(
                    description = "The sum of the closing balances of the posting accounts whose normal side "
                            + "is debit (assets and expenses), in the minor unit of its currency.")
            long closingDebitBalances,

            @Schema(
                    description = "The sum of the closing balances of the posting accounts whose normal side "
                            + "is credit (liabilities, equity and income), in the minor unit of its currency.")
            long closingCreditBalances,

            @Schema(
                    description = "The report's equalities, in this order: `period_debits_equal_credits`, "
                            + "`opening_debit_balances_equal_credit_balances`, "
                            + "`closing_debit_balances_equal_credit_balances` and, when the period runs until "
                            + "now, `closing_balances_equal_ledger_balances`.")
            List<CheckResponse> checks,

            @Schema(description = "Whether every equality holds.")
            boolean balanced) {}

    private final StatementQueries statements;
    private final TrialBalanceService trialBalances;
    private final ReportMetrics metrics;
    private final ObservationRegistry observations;

    public ReportController(
            StatementQueries statements,
            TrialBalanceService trialBalances,
            ReportMetrics metrics,
            ObservationRegistry observations) {
        this.statements = statements;
        this.trialBalances = trialBalances;
        this.metrics = metrics;
        this.observations = observations;
    }

    /** A statement page: {@code accountId} or {@code walletId}, {@code from}, and {@code to} (now when absent). */
    @Operation(
            summary = "Reads a page of an account's statement",
            description = "Reads the statement of one posting account, or of a wallet's account, for the period, from "
                    + "the movements projection in one snapshot. The answer holds the balance before the period, the "
                    + "period's debits and credits, the balance at its end on the account's normal side, the equality "
                    + "that ties them, how far the projection covers the period, and a page of movements, each with "
                    + "the balance after it. It is a management report of this product, not a financial statement.")
    @ApiProblems({"wallet-not-found", "account-not-found", "statement-account-required", "report-period-too-long"})
    @GetMapping("/statement")
    @RequiresPermission(Permission.REPORTS_VIEW)
    public StatementResponse statement(
            ActiveOrganization active,
            @Parameter(description = "The posting account of the statement; send it or `walletId`, not both.")
                    @RequestParam(required = false)
                    UUID accountId,
            @Parameter(description = "The wallet whose account the statement is of; send it or `accountId`, not both.")
                    @RequestParam(required = false)
                    UUID walletId,
            @Parameter(
                            required = true,
                            description = "The start of the period, included. Required, as an instant; the period "
                                    + "lasts at most 366 days unless configured otherwise.")
                    @RequestParam(required = false)
                    String from,
            @Parameter(description = "The end of the period, excluded; now when left out. It comes after `from`.")
                    @RequestParam(required = false)
                    String to,
            @Parameter(description = "The `nextCursor` of the previous page; left out for the first page.")
                    @RequestParam(required = false)
                    String cursor,
            @Parameter(description = "The page size, from 1 to 200; 100 when left out.")
                    @RequestParam(defaultValue = "100")
                    int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        long started = System.nanoTime();
        Movement after = cursor == null || cursor.isBlank() ? null : decode(cursor);
        StatementPage page;
        try {
            page = observe(
                    "statement",
                    "json",
                    () -> statements.page(
                            active,
                            accountId,
                            walletId,
                            instant("from", from),
                            instant("to", to),
                            after == null ? null : after.entryId(),
                            after == null ? null : after.lineNumber(),
                            limit));
        } catch (ApiProblem refused) {
            metrics.refused("statement", "json", refused.slug());
            throw refused;
        }
        StatementAccount account = page.account();
        String normal = account.account().type().normalSide().code();
        long grows = "debit".equals(normal)
                ? page.summary().debits()
                : page.summary().credits();
        long lowers = "debit".equals(normal)
                ? page.summary().credits()
                : page.summary().debits();
        long expected = page.summary().openingBalance() + grows - lowers;
        StatementResponse response = new StatementResponse(
                account.account().id(),
                account.account().code(),
                account.account().name(),
                account.walletId(),
                account.account().currency(),
                normal,
                page.from(),
                page.to(),
                page.summary().openingBalance(),
                page.summary().debits(),
                page.summary().credits(),
                page.summary().closingBalance(),
                page.summary().movements(),
                new CheckResponse(
                        "opening_plus_movements_equals_closing",
                        expected,
                        page.summary().closingBalance(),
                        expected == page.summary().closingBalance()),
                CoverageResponse.of(page.coverage()),
                page.items().stream()
                        .map(line -> {
                            Movement movement = line.movement();
                            return new StatementLineResponse(
                                    movement.entryId(),
                                    movement.lineNumber(),
                                    movement.entryKind(),
                                    movement.originType() == null
                                            ? null
                                            : new MovementController.OriginResponse(
                                                    movement.originType(), movement.originId()),
                                    movement.reverses(),
                                    movement.side(),
                                    movement.amount(),
                                    movement.recordedAt(),
                                    line.balanceAfter());
                        })
                        .toList(),
                page.more() ? encode(page.last()) : null);
        metrics.served("statement", "json", response.items().size(), -1, Duration.ofNanos(System.nanoTime() - started));
        return response;
    }

    /** The whole statement as CSV, streamed. A complete period always gives the same bytes. */
    @Operation(
            summary = "Downloads an account's statement as CSV",
            description = "Writes the whole statement of the period, from one snapshot of the movements projection, as "
                    + "a CSV file named `statement-<account code>-<start day>-<end day, or now>.csv`; a statement "
                    + "that would pass 100,000 rows, unless configured otherwise, is refused before anything is "
                    + "written. Its columns are "
                    + "account_id, account_code, currency, normal_side, record, instant, entry_id, line_number, "
                    + "entry_kind, origin_type, origin_id, reverses_entry_id, debit, credit and balance, and every row "
                    + "repeats the first four. The `record` column says what each row is: `opening` (instant: the "
                    + "start; balance: the balance before the period), one `movement` per line of the account, oldest "
                    + "first (with its entry, its debit or credit, and the balance after it), `totals` (the period's "
                    + "debits and credits), `closing` (instant: the end; balance: the closing balance), and last "
                    + "`complete` (instant: the end) or `incomplete` (instant: until when the projection is up to "
                    + "date, with the reason in entry_kind). Amounts are in the minor unit of the currency, and a text "
                    + "that starts like a spreadsheet formula starts with an apostrophe.")
    @ApiProblems({
        "wallet-not-found",
        "account-not-found",
        "statement-account-required",
        "report-period-too-long",
        "report-too-many-rows"
    })
    @ApiResponse(
            responseCode = "200",
            description = "OK",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string")))
    @GetMapping("/statement.csv")
    @RequiresPermission(Permission.REPORTS_VIEW)
    public void statementCsv(
            ActiveOrganization active,
            @Parameter(description = "The posting account of the statement; send it or `walletId`, not both.")
                    @RequestParam(required = false)
                    UUID accountId,
            @Parameter(description = "The wallet whose account the statement is of; send it or `accountId`, not both.")
                    @RequestParam(required = false)
                    UUID walletId,
            @Parameter(
                            required = true,
                            description = "The start of the period, included. Required, as an instant; the period "
                                    + "lasts at most 366 days unless configured otherwise.")
                    @RequestParam(required = false)
                    String from,
            @Parameter(description = "The end of the period, excluded; now when left out. It comes after `from`.")
                    @RequestParam(required = false)
                    String to,
            HttpServletResponse response) {
        long started = System.nanoTime();
        Instant start = instant("from", from);
        Instant end = instant("to", to);
        try {
            StatementAccount account = statements.describe(active, accountId, walletId);
            Written written = observe(
                    "statement",
                    "csv",
                    () -> statements.csv(active, accountId, walletId, start, end, () -> {
                        String name = "statement-" + account.account().code() + "-" + day(start) + "-"
                                + (end == null ? "now" : day(end)) + ".csv";
                        return csvStream(response, name);
                    }));
            metrics.served(
                    "statement", "csv", written.rows(), written.bytes(), Duration.ofNanos(System.nanoTime() - started));
        } catch (ApiProblem refused) {
            metrics.refused("statement", "csv", refused.slug());
            throw refused;
        }
    }

    /** The trial balance of {@code currency} for [from, to): until now when {@code to} is absent. */
    @Operation(
            summary = "Reads the trial balance of one currency",
            description = "Reads the ledger's own lines in one snapshot, never the movements projection: for every "
                    + "posting account of the currency, its balance at the start of the period, its debits and credits "
                    + "in it and its balance at the end, each on the account's normal side, with a subtotal for every "
                    + "group up to the five classes. The answer adds the period's totals and the report's equalities, "
                    + "each with both of its sides. When the period runs until now, each posting account also carries "
                    + "its ledger balance, and one more equality compares the two. It is a management report of this "
                    + "product, made with its example chart, not a financial statement.")
    @ApiProblems({"report-period-too-long", "report-too-many-rows"})
    @GetMapping("/trial-balance")
    @RequiresPermission(Permission.REPORTS_VIEW)
    public TrialBalanceResponse trialBalance(
            ActiveOrganization active,
            @Parameter(
                            required = true,
                            description = "The currency, by its ISO 4217 code: three letters, in upper or lower case."
                                    + " Required.")
                    @RequestParam(required = false)
                    String currency,
            @Parameter(
                            required = true,
                            description = "The start of the period, included. Required, as an instant; the period "
                                    + "lasts at most 366 days unless configured otherwise.")
                    @RequestParam(required = false)
                    String from,
            @Parameter(description = "The end of the period, excluded; now when left out. It comes after `from`.")
                    @RequestParam(required = false)
                    String to) {
        long started = System.nanoTime();
        TrialBalance report;
        try {
            report = observe(
                    "trial_balance",
                    "json",
                    () -> trialBalances.read(active, currency, instant("from", from), instant("to", to)));
        } catch (ApiProblem refused) {
            metrics.refused("trial_balance", "json", refused.slug());
            throw refused;
        }
        TrialBalanceResponse response = new TrialBalanceResponse(
                report.currency(),
                report.from(),
                report.to(),
                report.asOf(),
                report.rows().stream().map(TrialBalanceRowResponse::of).toList(),
                report.totalDebits(),
                report.totalCredits(),
                report.openingDebitBalances(),
                report.openingCreditBalances(),
                report.closingDebitBalances(),
                report.closingCreditBalances(),
                report.checks().stream().map(ReportController::check).toList(),
                report.balanced());
        metrics.served(
                "trial_balance", "json", response.rows().size(), -1, Duration.ofNanos(System.nanoTime() - started));
        return response;
    }

    @Operation(
            summary = "Downloads the trial balance of one currency as CSV",
            description = "Writes the same trial balance as a CSV file named "
                    + "`trial-balance-<currency>-<start day>-<end day, or now>.csv`. Its columns are record, currency, "
                    + "code, name, type, kind, level, normal_side, opening_balance, debits, credits, closing_balance, "
                    + "ledger_balance and holds. The `record` column says what each row is: one `account` per row of "
                    + "the report, then one `totals` with the period's debits and credits, then one `check` per "
                    + "equality, with its name in code, its left side in opening_balance, its right side in "
                    + "closing_balance, and whether it holds in holds. Amounts are in the minor unit of the currency, "
                    + "and a text that starts like a spreadsheet formula starts with an apostrophe.")
    @ApiProblems({"report-period-too-long", "report-too-many-rows"})
    @ApiResponse(
            responseCode = "200",
            description = "OK",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string")))
    @GetMapping("/trial-balance.csv")
    @RequiresPermission(Permission.REPORTS_VIEW)
    public void trialBalanceCsv(
            ActiveOrganization active,
            @Parameter(
                            required = true,
                            description = "The currency, by its ISO 4217 code: three letters, in upper or lower case."
                                    + " Required.")
                    @RequestParam(required = false)
                    String currency,
            @Parameter(
                            required = true,
                            description = "The start of the period, included. Required, as an instant; the period "
                                    + "lasts at most 366 days unless configured otherwise.")
                    @RequestParam(required = false)
                    String from,
            @Parameter(description = "The end of the period, excluded; now when left out. It comes after `from`.")
                    @RequestParam(required = false)
                    String to,
            HttpServletResponse response) {
        long started = System.nanoTime();
        TrialBalance report;
        try {
            report = observe(
                    "trial_balance",
                    "csv",
                    () -> trialBalances.read(active, currency, instant("from", from), instant("to", to)));
        } catch (ApiProblem refused) {
            metrics.refused("trial_balance", "csv", refused.slug());
            throw refused;
        }
        Csv csv = new Csv(csvStream(
                response,
                "trial-balance-" + report.currency() + "-" + day(report.from()) + "-"
                        + (report.to() == null ? "now" : day(report.to())) + ".csv"));
        csv.row(
                "record",
                "currency",
                "code",
                "name",
                "type",
                "kind",
                "level",
                "normal_side",
                "opening_balance",
                "debits",
                "credits",
                "closing_balance",
                "ledger_balance",
                "holds");
        for (Row row : report.rows()) {
            csv.row(
                    "account",
                    report.currency(),
                    row.account().code(),
                    row.account().name(),
                    row.account().type().code(),
                    row.account().kind().code(),
                    row.level(),
                    row.normalSide().code(),
                    row.openingBalance(),
                    row.debits(),
                    row.credits(),
                    row.closingBalance(),
                    row.ledgerBalance(),
                    null);
        }
        csv.row(
                "totals",
                report.currency(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                report.totalDebits(),
                report.totalCredits(),
                null,
                null,
                null);
        for (Check check : report.checks()) {
            csv.row(
                    "check",
                    report.currency(),
                    check.name(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    check.left(),
                    null,
                    null,
                    check.right(),
                    null,
                    check.holds());
        }
        csv.flush();
        metrics.served("trial_balance", "csv", csv.rows(), csv.bytes(), Duration.ofNanos(System.nanoTime() - started));
    }

    private <T> T observe(String report, String format, java.util.function.Supplier<T> reading) {
        return Observation.createNotStarted("ledger.reports.read", observations)
                .contextualName("read " + report.replace('_', ' '))
                .lowCardinalityKeyValue("report", report)
                .lowCardinalityKeyValue("format", format)
                .observe(reading);
    }

    private static CheckResponse check(Check check) {
        return new CheckResponse(check.name(), check.left(), check.right(), check.holds());
    }

    private static java.io.OutputStream csvStream(HttpServletResponse response, String name) {
        Downloads.apply(response, Downloads.CSV, name);
        try {
            return response.getOutputStream();
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    private static String day(Instant instant) {
        return instant == null ? "start" : instant.toString().substring(0, 10);
    }

    private static Instant instant(String parameter, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value.strip());
        } catch (DateTimeParseException malformed) {
            throw CommonProblems.invalidParameter(
                    parameter, "The value of " + parameter + " is not an ISO 8601 instant.");
        }
    }

    /** The cursor: the entry and line of the last movement of a page, in URL-safe Base64. */
    private static String encode(Movement movement) {
        ByteBuffer bytes = ByteBuffer.allocate(18);
        bytes.putLong(movement.entryId().getMostSignificantBits())
                .putLong(movement.entryId().getLeastSignificantBits())
                .putShort((short) movement.lineNumber());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.array());
    }

    private static Movement decode(String cursor) {
        byte[] bytes;
        try {
            bytes = Base64.getUrlDecoder().decode(cursor.strip());
        } catch (IllegalArgumentException malformed) {
            bytes = new byte[0];
        }
        if (bytes.length != 18) {
            throw CommonProblems.invalidParameter(
                    "cursor", "The cursor is not valid: pass the nextCursor of a previous page.");
        }
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        UUID entryId = new UUID(buffer.getLong(), buffer.getLong());
        return new Movement(entryId, buffer.getShort(), null, 0, null, null, null, null, null, null);
    }
}
