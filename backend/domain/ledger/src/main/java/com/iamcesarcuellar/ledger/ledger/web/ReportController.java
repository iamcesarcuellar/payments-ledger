package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.accounts.AccountKind;
import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountType;
import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.reports.Csv;
import com.iamcesarcuellar.ledger.common.reports.ReportMetrics;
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
import org.springframework.http.HttpHeaders;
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
            UUID entryId,
            int lineNumber,
            String entryKind,
            MovementController.OriginResponse origin,
            UUID reverses,
            String side,
            long amount,
            Instant recordedAt,
            long balanceAfter) {}

    /** One of a report's equalities, with both of its sides: {@code holds} says whether they are equal. */
    public record CheckResponse(String name, long left, long right, boolean holds) {}

    /**
     * How far the statement can be trusted. {@code complete} only when the period has ended and the projection holds every
     * line of the account recorded before its end; otherwise {@code reason} (period_not_ended or projection_behind) and
     * {@code upToDate}, until when it holds every line.
     */
    public record CoverageResponse(
            boolean complete, String reason, Instant upToDate, Instant checkedAt, String projectionStatus) {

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
            UUID accountId,
            String accountCode,
            String accountName,
            UUID walletId,
            String currency,
            String normalSide,
            Instant from,
            Instant to,
            long openingBalance,
            long debits,
            long credits,
            long closingBalance,
            long movements,
            CheckResponse check,
            CoverageResponse coverage,
            List<StatementLineResponse> items,
            String nextCursor) {}

    /** One row of the trial balance: a posting account, or the subtotal of a group (the five classes at level 0). */
    public record TrialBalanceRowResponse(
            UUID accountId,
            String code,
            String name,
            AccountPurpose purpose,
            AccountType type,
            AccountKind kind,
            int level,
            UUID parentId,
            UUID walletId,
            String normalSide,
            long openingBalance,
            long debits,
            long credits,
            long closingBalance,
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
            String currency,
            Instant from,
            Instant to,
            Instant asOf,
            List<TrialBalanceRowResponse> rows,
            long totalDebits,
            long totalCredits,
            long openingDebitBalances,
            long openingCreditBalances,
            long closingDebitBalances,
            long closingCreditBalances,
            List<CheckResponse> checks,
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
    @GetMapping("/statement")
    @RequiresPermission(Permission.REPORTS_VIEW)
    public StatementResponse statement(
            ActiveOrganization active,
            @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) UUID walletId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "100") int limit) {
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
    @GetMapping("/statement.csv")
    @RequiresPermission(Permission.REPORTS_VIEW)
    public void statementCsv(
            ActiveOrganization active,
            @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) UUID walletId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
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
    @GetMapping("/trial-balance")
    @RequiresPermission(Permission.REPORTS_VIEW)
    public TrialBalanceResponse trialBalance(
            ActiveOrganization active,
            @RequestParam(required = false) String currency,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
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

    @GetMapping("/trial-balance.csv")
    @RequiresPermission(Permission.REPORTS_VIEW)
    public void trialBalanceCsv(
            ActiveOrganization active,
            @RequestParam(required = false) String currency,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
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
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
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
