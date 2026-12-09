package com.iamcesarcuellar.ledger.payouts.web;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.reports.Csv;
import com.iamcesarcuellar.ledger.common.reports.ReportMetrics;
import com.iamcesarcuellar.ledger.common.web.Downloads;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.payouts.internal.SettlementService;
import com.iamcesarcuellar.ledger.payouts.internal.SettlementService.Category;
import com.iamcesarcuellar.ledger.payouts.internal.SettlementService.Check;
import com.iamcesarcuellar.ledger.payouts.internal.SettlementService.Operation;
import com.iamcesarcuellar.ledger.payouts.internal.SettlementService.Payments;
import com.iamcesarcuellar.ledger.payouts.internal.SettlementService.Payouts;
import com.iamcesarcuellar.ledger.payouts.internal.SettlementService.Settlement;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * A merchant's settlement (ADR 105): for a merchant's wallet and a period [from, to), what its payments were credited and
 * charged, its returns and refunds, its payouts, what the release schedule still keeps apart at the end, and the wallet's
 * opening and closing balances, with the equality that ties it to the ledger and the detail of every operation with its
 * identifiers. No payer's name, no document. A management report of this product: not a financial statement, not a
 * certificate, not a report for any authority.
 */
@RestController
@RequestMapping("/api/v1/reports")
public class SettlementController {

    public record SettlementWalletResponse(UUID id, UUID accountId, String accountCode, String currency) {}

    /** Named apart from the other reports' checks, so that each record has a schema of its own (ADR 286). */
    @Schema(name = "SettlementCheckResponse")
    public record CheckResponse(String name, long left, long right, boolean holds) {}

    public record CategoryResponse(long count, long amount) {

        static CategoryResponse of(Category category) {
            return new CategoryResponse(category.count(), category.amount());
        }
    }

    /** The payments credited in the period: their amount, the fee, the VAT on the fee, the withholdings and the net. */
    public record PaymentsResponse(long count, long gross, long fee, long vat, long withholdings, long net) {}

    /** Payouts by step in the period; {@code rejectedToWallet} and {@code returnedToWallet} came back to the wallet. */
    public record PayoutsResponse(
            CategoryResponse requested,
            CategoryResponse cancelled,
            CategoryResponse paid,
            CategoryResponse rejected,
            CategoryResponse rejectedToWallet,
            CategoryResponse returned,
            CategoryResponse returnedToWallet) {}

    /** One operation of the period with its identifiers; {@code walletEffect} is what it did to the wallet's balance. */
    public record OperationResponse(
            String type,
            UUID operationId,
            UUID paymentId,
            UUID entryId,
            String entryKind,
            Instant recordedAt,
            Long gross,
            Long fee,
            Long vat,
            Long withholdings,
            Long payoutAmount,
            long walletEffect,
            String creditedTo) {

        static OperationResponse of(Operation operation) {
            return new OperationResponse(
                    operation.type(),
                    operation.operationId(),
                    operation.paymentId(),
                    operation.entryId(),
                    operation.entryKind(),
                    operation.recordedAt(),
                    operation.gross(),
                    operation.fee(),
                    operation.vat(),
                    operation.withholdings(),
                    operation.payoutAmount(),
                    operation.walletEffect(),
                    operation.creditedTo() == null
                            ? null
                            : operation.creditedTo().code());
        }
    }

    /**
     * The settlement. {@code added} and {@code subtracted} are everything that raised and lowered the wallet's balance in
     * the period; {@code computedClosing} is the opening plus the one minus the other, and {@code closingBalance} the
     * ledger's balance of the wallet at the end ({@code ledgerBalance} its materialized balance when the period runs
     * until now). {@code releaseHeld} is what the release schedule still keeps apart at the end.
     */
    public record SettlementResponse(
            SettlementWalletResponse wallet,
            Instant from,
            Instant to,
            Instant asOf,
            long openingBalance,
            PaymentsResponse payments,
            CategoryResponse returns,
            CategoryResponse refunds,
            PayoutsResponse payouts,
            CategoryResponse otherCredits,
            CategoryResponse otherDebits,
            long added,
            long subtracted,
            long computedClosing,
            long closingBalance,
            Long ledgerBalance,
            long releaseHeld,
            int releaseHolds,
            List<CheckResponse> checks,
            boolean balanced,
            List<OperationResponse> operations) {}

    private final SettlementService settlements;
    private final ReportMetrics metrics;
    private final ObservationRegistry observations;

    public SettlementController(
            SettlementService settlements, ReportMetrics metrics, ObservationRegistry observations) {
        this.settlements = settlements;
        this.metrics = metrics;
        this.observations = observations;
    }

    /** The settlement of a merchant's wallet for [from, to): until now when {@code to} is absent. */
    @GetMapping("/merchant-settlement")
    @RequiresPermission(Permission.REPORTS_VIEW)
    public SettlementResponse settlement(
            ActiveOrganization active,
            @RequestParam UUID walletId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        long started = System.nanoTime();
        Settlement settlement =
                read("json", () -> settlements.read(active, walletId, instant("from", from), instant("to", to)));
        SettlementResponse response = response(settlement);
        metrics.served(
                "merchant_settlement",
                "json",
                response.operations().size(),
                -1,
                Duration.ofNanos(System.nanoTime() - started));
        return response;
    }

    @GetMapping("/merchant-settlement.csv")
    @RequiresPermission(Permission.REPORTS_VIEW)
    public void settlementCsv(
            ActiveOrganization active,
            @RequestParam UUID walletId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            HttpServletResponse response) {
        long started = System.nanoTime();
        Settlement s = read("csv", () -> settlements.read(active, walletId, instant("from", from), instant("to", to)));
        Downloads.apply(
                response,
                Downloads.CSV,
                "merchant-settlement-" + s.wallet().accountCode() + "-"
                        + s.from().toString().substring(0, 10) + "-"
                        + (s.to() == null ? "now" : s.to().toString().substring(0, 10)) + ".csv");
        Csv csv;
        try {
            csv = new Csv(response.getOutputStream());
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
        csv.row(
                "record",
                "name",
                "count",
                "amount",
                "left",
                "right",
                "holds",
                "operation_type",
                "operation_id",
                "payment_id",
                "entry_id",
                "entry_kind",
                "recorded_at",
                "gross",
                "fee",
                "vat",
                "withholdings",
                "payout_amount",
                "wallet_effect",
                "credited_to");
        summary(csv, "opening_balance", null, s.openingBalance());
        summary(csv, "payments_gross", s.payments().count(), s.payments().gross());
        summary(csv, "payments_fee", s.payments().count(), s.payments().fee());
        summary(csv, "payments_vat", s.payments().count(), s.payments().vat());
        summary(csv, "payments_withholdings", s.payments().count(), s.payments().withholdings());
        summary(csv, "payments_net", s.payments().count(), s.payments().net());
        summary(csv, "returns", s.returns().count(), s.returns().amount());
        summary(csv, "refunds", s.refunds().count(), s.refunds().amount());
        summary(
                csv,
                "payouts_requested",
                s.payouts().requested().count(),
                s.payouts().requested().amount());
        summary(
                csv,
                "payouts_cancelled",
                s.payouts().cancelled().count(),
                s.payouts().cancelled().amount());
        summary(
                csv,
                "payouts_paid",
                s.payouts().paid().count(),
                s.payouts().paid().amount());
        summary(
                csv,
                "payouts_rejected",
                s.payouts().rejected().count(),
                s.payouts().rejected().amount());
        summary(
                csv,
                "payouts_rejected_to_wallet",
                s.payouts().rejectedToWallet().count(),
                s.payouts().rejectedToWallet().amount());
        summary(
                csv,
                "payouts_returned",
                s.payouts().returned().count(),
                s.payouts().returned().amount());
        summary(
                csv,
                "payouts_returned_to_wallet",
                s.payouts().returnedToWallet().count(),
                s.payouts().returnedToWallet().amount());
        summary(csv, "other_credits", s.otherCredits().count(), s.otherCredits().amount());
        summary(csv, "other_debits", s.otherDebits().count(), s.otherDebits().amount());
        summary(csv, "added", null, s.added());
        summary(csv, "subtracted", null, s.subtracted());
        summary(csv, "computed_closing", null, s.computedClosing());
        summary(csv, "closing_balance", null, s.closingBalance());
        if (s.ledgerBalance() != null) {
            summary(csv, "ledger_balance", null, s.ledgerBalance());
        }
        summary(csv, "release_held", (long) s.releaseHolds(), s.releaseHeld());
        for (Check check : s.checks()) {
            csv.row(
                    "check",
                    check.name(),
                    null,
                    null,
                    check.left(),
                    check.right(),
                    check.holds(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);
        }
        for (Operation operation : s.operations()) {
            csv.row(
                    "operation",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    operation.type(),
                    operation.operationId(),
                    operation.paymentId(),
                    operation.entryId(),
                    operation.entryKind(),
                    operation.recordedAt(),
                    operation.gross(),
                    operation.fee(),
                    operation.vat(),
                    operation.withholdings(),
                    operation.payoutAmount(),
                    operation.walletEffect(),
                    operation.creditedTo() == null
                            ? null
                            : operation.creditedTo().code());
        }
        csv.flush();
        metrics.served(
                "merchant_settlement", "csv", csv.rows(), csv.bytes(), Duration.ofNanos(System.nanoTime() - started));
    }

    private Settlement read(String format, Supplier<Settlement> reading) {
        try {
            return Observation.createNotStarted("ledger.reports.read", observations)
                    .contextualName("read merchant settlement")
                    .lowCardinalityKeyValue("report", "merchant_settlement")
                    .lowCardinalityKeyValue("format", format)
                    .observe(reading);
        } catch (ApiProblem refused) {
            metrics.refused("merchant_settlement", format, refused.slug());
            throw refused;
        }
    }

    private static void summary(Csv csv, String name, Long count, long amount) {
        csv.row(
                "summary", name, count, amount, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null);
    }

    private static SettlementResponse response(Settlement s) {
        Payments payments = s.payments();
        Payouts payouts = s.payouts();
        return new SettlementResponse(
                new SettlementWalletResponse(
                        s.wallet().id(),
                        s.wallet().accountId(),
                        s.wallet().accountCode(),
                        s.wallet().currency()),
                s.from(),
                s.to(),
                s.asOf(),
                s.openingBalance(),
                new PaymentsResponse(
                        payments.count(),
                        payments.gross(),
                        payments.fee(),
                        payments.vat(),
                        payments.withholdings(),
                        payments.net()),
                CategoryResponse.of(s.returns()),
                CategoryResponse.of(s.refunds()),
                new PayoutsResponse(
                        CategoryResponse.of(payouts.requested()),
                        CategoryResponse.of(payouts.cancelled()),
                        CategoryResponse.of(payouts.paid()),
                        CategoryResponse.of(payouts.rejected()),
                        CategoryResponse.of(payouts.rejectedToWallet()),
                        CategoryResponse.of(payouts.returned()),
                        CategoryResponse.of(payouts.returnedToWallet())),
                CategoryResponse.of(s.otherCredits()),
                CategoryResponse.of(s.otherDebits()),
                s.added(),
                s.subtracted(),
                s.computedClosing(),
                s.closingBalance(),
                s.ledgerBalance(),
                s.releaseHeld(),
                s.releaseHolds(),
                s.checks().stream()
                        .map(check -> new CheckResponse(check.name(), check.left(), check.right(), check.holds()))
                        .toList(),
                s.balanced(),
                s.operations().stream().map(OperationResponse::of).toList());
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
}
