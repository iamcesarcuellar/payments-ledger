package com.iamcesarcuellar.ledger.payouts.web;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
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
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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

    public record SettlementWalletResponse(
            @Schema(description = "The wallet's identifier.")
            UUID id,

            @Schema(description = "The identifier of the wallet's account.")
            UUID accountId,

            @Schema(description = "The code of the wallet's account in the chart of accounts.")
            String accountCode,

            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency) {}

    /** Named apart from the other reports' checks, so that each record has a schema of its own (ADR 286). */
    @Schema(name = "SettlementCheckResponse")
    public record CheckResponse(
            @Schema(
                    description = "The equality. "
                            + "`opening_plus_additions_minus_subtractions_equals_closing`: the opening "
                            + "balance, plus `added`, minus `subtracted`, gives the closing balance; "
                            + "`closing_equals_ledger_balance`, only when the period runs until now: the "
                            + "closing balance equals the wallet's ledger balance; "
                            + "`payment_charges_as_recorded`: what each payment left in the wallet is the net "
                            + "recorded for it, its amount minus its fee, VAT and withholdings.",
                    allowableValues = {
                        "opening_plus_additions_minus_subtractions_equals_closing",
                        "closing_equals_ledger_balance",
                        "payment_charges_as_recorded"
                    })
            String name,

            @Schema(
                    description = "The left side, in the minor unit of the currency; for "
                            + "`payment_charges_as_recorded`, how many payments match.")
            long left,

            @Schema(
                    description = "The right side, in the minor unit of the currency; for "
                            + "`payment_charges_as_recorded`, how many payments were counted.")
            long right,

            @Schema(description = "Whether both sides are equal.")
            boolean holds) {}

    public record CategoryResponse(
            @Schema(description = "How many operations.") long count,

            @Schema(description = "What they add up to, in the minor unit of its currency.")
            long amount) {

        static CategoryResponse of(Category category) {
            return new CategoryResponse(category.count(), category.amount());
        }
    }

    /** The payments credited in the period: their amount, the fee, the VAT on the fee, the withholdings and the net. */
    public record PaymentsResponse(
            @Schema(description = "How many payments the wallet was credited in the period.")
            long count,

            @Schema(description = "What those payments brought before charges, in the minor unit of its currency.")
            long gross,

            @Schema(description = "The fees charged on them, in the minor unit of its currency.")
            long fee,

            @Schema(description = "The VAT on those fees, in the minor unit of its currency.")
            long vat,

            @Schema(description = "What was withheld from them, in the minor unit of its currency.")
            long withholdings,

            @Schema(
                    description = "What they left in the wallet: what each payment's entry did to its balance, "
                            + "added up, in the minor unit of its currency.")
            long net) {}

    /** Payouts by step in the period; {@code rejectedToWallet} and {@code returnedToWallet} came back to the wallet. */
    public record PayoutsResponse(
            @Schema(description = "Payouts requested: how many, and what they took out of the wallet.")
            CategoryResponse requested,

            @Schema(
                    description = "Payouts cancelled before any batch whose money came back to the wallet: "
                            + "how many, and how much.")
            CategoryResponse cancelled,

            @Schema(
                    description = "Payouts the simulated bank paid: how many, and how much. They do not move "
                            + "the wallet.")
            CategoryResponse paid,

            @Schema(
                    description = "Payouts the simulated bank rejected: how many, and how much, whether they "
                            + "came back to the wallet or, the wallet being closed, went to payouts to return.")
            CategoryResponse rejected,

            @Schema(description = "The part of `rejected` that came back to the wallet.")
            CategoryResponse rejectedToWallet,

            @Schema(
                    description = "Payouts the simulated bank returned after paying them: how many, and how "
                            + "much, whether they came back to the wallet or, the wallet being closed, went to "
                            + "payouts to return.")
            CategoryResponse returned,

            @Schema(description = "The part of `returned` that came back to the wallet.")
            CategoryResponse returnedToWallet) {}

    /** One operation of the period with its identifiers; {@code walletEffect} is what it did to the wallet's balance. */
    public record OperationResponse(
            @Schema(
                    description = "What the operation is. `payment`: a payment credited to the wallet; "
                            + "`return`: a payment returned through the rail; `refund`: a refund of a payment; "
                            + "`payout_requested`: a payout taken out of the wallet; `payout_cancelled`: a "
                            + "payout cancelled and given back; `payout_paid`: a payout the simulated bank "
                            + "paid; `payout_rejected`: a payout the bank rejected; `payout_returned`: a "
                            + "payout the bank returned after paying it; `other`: anything else that moved "
                            + "the wallet, such as a manual entry or a reversal.",
                    allowableValues = {
                        "payment",
                        "return",
                        "refund",
                        "payout_requested",
                        "payout_cancelled",
                        "payout_paid",
                        "payout_rejected",
                        "payout_returned",
                        "other"
                    })
            String type,

            @Schema(
                    description = "The identifier of the payment, the return, the refund or the payout; for "
                            + "`other`, of what its entry comes from, null for a manual entry or a reversal.")
            UUID operationId,

            @Schema(description = "The payment's identifier, for a payment, a return or a refund; null otherwise.")
            UUID paymentId,

            @Schema(description = "The identifier of the operation's entry.")
            UUID entryId,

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

            @Schema(description = "When the entry was recorded.")
            Instant recordedAt,

            @Schema(
                    description = "The payment's amount before charges, or the return's or the refund's "
                            + "amount, in the minor unit of its currency; null for the other types.")
            Long gross,

            @Schema(
                    description = "The fee charged on the payment, in the minor unit of its currency; null "
                            + "unless the operation is a payment.")
            Long fee,

            @Schema(
                    description = "The VAT on the payment's fee, in the minor unit of its currency; null "
                            + "unless the operation is a payment.")
            Long vat,

            @Schema(
                    description = "What was withheld from the payment, in the minor unit of its currency; null "
                            + "unless the operation is a payment.")
            Long withholdings,

            @Schema(
                    description = "The payout's amount, in the minor unit of its currency; null unless the "
                            + "operation is a payout.")
            Long payoutAmount,

            @Schema(
                    description = "What the operation did to the wallet's balance, in the minor unit of its "
                            + "currency: above 0 when it raised it, below 0 when it lowered it, 0 when it did "
                            + "not move it.")
            long walletEffect,

            @Schema(
                    description = "Where the money of a cancelled, rejected or returned payout went back to; "
                            + "null for the other types. `wallet`: the wallet; `payouts_to_return`: the "
                            + "account of payouts owed back to the holder of a closed wallet.",
                    allowableValues = {"wallet", "payouts_to_return"})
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
            @Schema(description = "The merchant's wallet.") SettlementWalletResponse wallet,

            @Schema(description = "The start of the period, included.")
            Instant from,

            @Schema(description = "The end of the period, excluded; null when the period runs until `asOf`.")
            Instant to,

            @Schema(description = "When the report's snapshot was taken.")
            Instant asOf,

            @Schema(
                    description =
                            "The wallet's balance at the start of the period, in the minor unit of its " + "currency.")
            long openingBalance,

            @Schema(description = "The payments credited to the wallet in the period, with what they were charged.")
            PaymentsResponse payments,

            @Schema(description = "Returns of the wallet's payments: how many, and what they took out of the wallet.")
            CategoryResponse returns,

            @Schema(description = "Refunds of the wallet's payments: how many, and what they took out of the wallet.")
            CategoryResponse refunds,

            @Schema(description = "The wallet's payouts in the period, by step.")
            PayoutsResponse payouts,

            @Schema(
                    description = "Anything else that raised the wallet's balance, such as a manual entry or a "
                            + "reversal: how many lines, and how much.")
            CategoryResponse otherCredits,

            @Schema(description = "Anything else that lowered the wallet's balance: how many lines, and how " + "much.")
            CategoryResponse otherDebits,

            @Schema(
                    description = "Everything that raised the wallet's balance, in the minor unit of its "
                            + "currency: the payments' net, the payouts cancelled, rejected or returned back "
                            + "to the wallet, and the other credits.")
            long added,

            @Schema(
                    description = "Everything that lowered the wallet's balance, in the minor unit of its "
                            + "currency: returns, refunds, payouts requested and the other debits.")
            long subtracted,

            @Schema(
                    description =
                            "`openingBalance` plus `added` minus `subtracted`, in the minor unit of its " + "currency.")
            long computedClosing,

            @Schema(
                    description = "The wallet's balance at the end of the period, from the ledger's lines, in "
                            + "the minor unit of its currency.")
            long closingBalance,

            @Schema(
                    description = "The wallet's ledger balance in the same snapshot, in the minor unit of its "
                            + "currency; only when the period runs until now, null otherwise.")
            Long ledgerBalance,

            @Schema(
                    description = "What the release schedule's holds still set aside at the end of the period, "
                            + "in the minor unit of its currency: part of the balance, but not available.")
            long releaseHeld,

            @Schema(description = "How many of the release schedule's holds are still active at the end.")
            int releaseHolds,

            @Schema(
                    description = "The report's equalities, in this order: "
                            + "`opening_plus_additions_minus_subtractions_equals_closing`, "
                            + "`closing_equals_ledger_balance` only when the period runs until now, and "
                            + "`payment_charges_as_recorded`.")
            List<CheckResponse> checks,

            @Schema(description = "Whether every equality holds.")
            boolean balanced,

            @Schema(description = "The period's operations, by when they were recorded, then by entry " + "identifier.")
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
    @io.swagger.v3.oas.annotations.Operation(
            summary = "Reads a merchant's settlement for a period",
            description = "Reads, in one snapshot of the ledger, every line of a merchant wallet's account in the "
                    + "period, each in its place: the payments credited with the fee, the VAT on the fee and the "
                    + "withholdings recorded for them, the returns and refunds, the payouts requested, cancelled, "
                    + "paid, rejected and returned, and anything else. The answer ties the opening balance, plus what "
                    + "was added, minus what was subtracted, to the closing balance in the ledger, shows what the "
                    + "release schedule still sets aside at the end, and lists every operation with its identifiers. "
                    + "It holds no payer's name and no document. It is a management report of this product, not a "
                    + "financial statement and not a certificate.")
    @ApiProblems({"wallet-not-found", "wallet-not-a-merchant", "report-period-too-long", "report-too-many-rows"})
    @GetMapping("/merchant-settlement")
    @RequiresPermission(Permission.REPORTS_VIEW)
    public SettlementResponse settlement(
            ActiveOrganization active,
            @Parameter(description = "The identifier of the merchant's wallet.") @RequestParam UUID walletId,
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

    @io.swagger.v3.oas.annotations.Operation(
            summary = "Downloads a merchant's settlement as CSV",
            description = "Writes the same settlement as a CSV file named "
                    + "`merchant-settlement-<account code>-<start day>-<end day, or now>.csv`. Its columns are record, "
                    + "name, count, amount, left, right, holds, operation_type, operation_id, payment_id, entry_id, "
                    + "entry_kind, recorded_at, gross, fee, vat, withholdings, payout_amount, wallet_effect and "
                    + "credited_to. The `record` column says what each row is: one `summary` (name, count and amount) "
                    + "per figure, in this order: opening_balance, payments_gross, payments_fee, payments_vat, "
                    + "payments_withholdings, payments_net, returns, refunds, payouts_requested, payouts_cancelled, "
                    + "payouts_paid, payouts_rejected, payouts_rejected_to_wallet, payouts_returned, "
                    + "payouts_returned_to_wallet, other_credits, other_debits, added, subtracted, computed_closing, "
                    + "closing_balance, ledger_balance (only when the period runs until now) and release_held (whose "
                    + "count is the holds); then one `check` (name, left, right and holds) per equality; then one "
                    + "`operation` per operation, in the columns from operation_type on. Amounts are in the minor unit "
                    + "of the currency, and a text that starts like a spreadsheet formula starts with an apostrophe.")
    @ApiProblems({"wallet-not-found", "wallet-not-a-merchant", "report-period-too-long", "report-too-many-rows"})
    @ApiResponse(
            responseCode = "200",
            description = "OK",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string")))
    @GetMapping("/merchant-settlement.csv")
    @RequiresPermission(Permission.REPORTS_VIEW)
    public void settlementCsv(
            ActiveOrganization active,
            @Parameter(description = "The identifier of the merchant's wallet.") @RequestParam UUID walletId,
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
