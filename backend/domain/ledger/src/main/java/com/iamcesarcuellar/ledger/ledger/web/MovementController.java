package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.ledger.projection.MovementQueries;
import com.iamcesarcuellar.ledger.ledger.projection.MovementQueries.Freshness;
import com.iamcesarcuellar.ledger.ledger.projection.MovementQueries.MovementLine;
import com.iamcesarcuellar.ledger.ledger.projection.MovementQueries.MovementPage;
import com.iamcesarcuellar.ledger.ledger.projection.MovementQueries.PeriodSummary;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.Movement;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The movements of an account, read from the movements projection (ADR 79), which the worker builds from the movements
 * topic: newest first, each with the account's balance after it, and the summary of a period. Every answer says how up
 * to date the projection is for the account. The journal entries themselves stay under /entries.
 */
@RestController
@RequestMapping("/api/v1/accounts/{accountId}/movements")
public class MovementController {

    private static final int MAX_LIMIT = 200;

    /** One movement: a line of an entry on this account, and the account's balance on its normal side after it. */
    public record MovementResponse(
            @Schema(description = "The identifier of the entry the movement is a line of.")
            UUID entryId,

            @Schema(description = "The line's number in its entry.")
            int lineNumber,

            @Schema(
                    description = "Why the entry exists. `manual`: recorded by hand through the API;"
                            + " `reversal`: undoes another entry; `hold_capture`: moves the money a hold set"
                            + " aside; `incoming_payment`: credits an incoming payment the simulated"
                            + " instant-payment rail settled; `payment_return`: gives back, through the rail,"
                            + " a payment that could not be applied, or what a returned payment was charged;"
                            + " `payout_request`: takes a payout's money out of its wallet into payouts in"
                            + " transit; `payout_cancellation`: gives back the money of a payout cancelled"
                            + " before any batch; `payout_settlement`: records that the simulated bank paid a"
                            + " payout, from the payout bank account; `payout_rejection`: gives back the"
                            + " money of a payout the bank rejected; `payout_return`: gives back, from the"
                            + " payout bank account, the money of a payout the bank returned after paying"
                            + " it; `reconciliation_adjustment`: settles a difference reconciliation found"
                            + " between the rail's clearing account and its settlement file.",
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

            @Schema(description = "The operation the entry comes from; null for manual entries and reversals.")
            OriginResponse origin,

            @Schema(
                    description = "The identifier of the entry that the movement's entry undoes; null unless"
                            + " that entry is a reversal.")
            UUID reverses,

            @Schema(
                    description = "The side of the line. `debit`: raises an asset or expense account and"
                            + " lowers the others; `credit`: raises a liability, equity or income account and"
                            + " lowers the others.",
                    allowableValues = {"debit", "credit"})
            String side,

            @Schema(description = "The line's amount, in the minor unit of its currency.")
            long amount,

            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(description = "When the entry was recorded.")
            Instant recordedAt,

            @Schema(
                    description = "The account's balance on its normal side just after this movement, in the"
                            + " minor unit of its currency, counted from the movements the projection holds.")
            long balanceAfter) {

        static MovementResponse of(MovementLine line) {
            Movement movement = line.movement();
            return new MovementResponse(
                    movement.entryId(),
                    movement.lineNumber(),
                    movement.entryKind(),
                    movement.originType() == null
                            ? null
                            : new OriginResponse(movement.originType(), movement.originId()),
                    movement.reverses(),
                    movement.side(),
                    movement.amount(),
                    movement.currency(),
                    movement.recordedAt(),
                    line.balanceAfter());
        }
    }

    /** Named apart from the entries' origin, so that each record has a schema of its own (ADR 286). */
    @Schema(name = "MovementOriginResponse")
    public record OriginResponse(
            @Schema(
                    description = "The type of operation, in lowercase words joined by underscores. The API"
                            + " writes these: `hold`: the hold whose capture the entry records;"
                            + " `incoming_payment`: an incoming payment; `payment_return`: the return of an"
                            + " incoming payment; `payout`: a payout by bank batch;"
                            + " `reconciliation_resolution`: the approved adjustment of a reconciliation"
                            + " difference.",
                    pattern = "^[a-z]+(_[a-z]+)*$")
            String type,

            @Schema(
                    description = "The operation's identifier: the hold's, the payment's, the return's, the"
                            + " payout's or the adjustment's.")
            UUID id) {}

    /**
     * How up to date the projection is for this account: {@code complete} when it shows every movement the ledger had at
     * {@code checkedAt}; otherwise it shows every movement recorded before {@code upToDate}. {@code status} is
     * {@code ready}, or {@code rebuilding} while it is read again from the start of its topic. Named apart from the
     * projections of the system's health, whose schema has other members (ADR 286).
     */
    @Schema(name = "MovementProjectionResponse")
    public record ProjectionResponse(
            @Schema(
                    description = "The state of the movements projection. `ready`: it follows the ledger's"
                            + " events as they come; `rebuilding`: it was emptied and is being filled again"
                            + " from the first event.",
                    allowableValues = {"ready", "rebuilding"})
            String status,

            @Schema(
                    description = "Whether the projection shows every movement the ledger had for the account"
                            + " at `checkedAt`: true when its debits and credits for the account equal the"
                            + " ledger's.")
            boolean complete,

            @Schema(
                    description = "The projection shows every movement of the account recorded before this"
                            + " instant: the instant of the oldest line it lacks, or `checkedAt` when it"
                            + " lacks none.")
            Instant upToDate,

            @Schema(description = "When the projection was compared with the ledger.")
            Instant checkedAt) {

        static ProjectionResponse of(Freshness freshness) {
            return new ProjectionResponse(
                    freshness.status(), freshness.complete(), freshness.upToDate(), freshness.checkedAt());
        }
    }

    public record MovementPageResponse(
            @Schema(description = "The account's identifier.")
            UUID accountId,

            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(
                    description = "The side on which the balance grows, set by the type. `debit`: debits"
                            + " raise the balance, for assets and expenses; `credit`: credits raise it, for"
                            + " the other types.",
                    allowableValues = {"debit", "credit"})
            String normalSide,

            @Schema(
                    description = "The page's movements, newest first, the lines of one entry from the last"
                            + " to the first.")
            List<MovementResponse> items,

            @Schema(description = "The cursor of the next page, passed back as `cursor`; null on the last page.")
            String nextCursor,

            @Schema(description = "How up to date the movements projection is for the account.")
            ProjectionResponse projection) {}

    /** What moved the account in [from, to): balances on its normal side, debits and credits in minor units. */
    public record MovementSummaryResponse(
            @Schema(description = "The account's identifier.")
            UUID accountId,

            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(
                    description = "The side on which the balance grows, set by the type. `debit`: debits"
                            + " raise the balance, for assets and expenses; `credit`: credits raise it, for"
                            + " the other types.",
                    allowableValues = {"debit", "credit"})
            String normalSide,

            @Schema(
                    description = "The start of the period, included; null when the request left it out, and"
                            + " the period starts at the account's first movement.")
            Instant from,

            @Schema(
                    description = "The end of the period, excluded: the request's `to`, or the time of the"
                            + " request when it left `to` out.")
            Instant to,

            @Schema(
                    description = "The account's balance on its normal side before the period, in the minor"
                            + " unit of its currency; 0 when `from` is null.")
            long openingBalance,

            @Schema(
                    description = "The sum of the account's debit movements in the period, in the minor unit"
                            + " of its currency.")
            long debits,

            @Schema(
                    description = "The sum of the account's credit movements in the period, in the minor unit"
                            + " of its currency.")
            long credits,

            @Schema(
                    description = "The account's balance on its normal side at the end of the period, in the"
                            + " minor unit of its currency: the opening balance moved by the period's debits"
                            + " and credits.")
            long closingBalance,

            @Schema(description = "How many movements the period holds.")
            long movements,

            @Schema(description = "How up to date the movements projection is for the account.")
            ProjectionResponse projection) {}

    private final MovementQueries queries;

    public MovementController(MovementQueries queries) {
        this.queries = queries;
    }

    /** Newest first, paged by cursor; {@code from} and {@code to} (instants, the end excluded) narrow it to a period. */
    @Operation(
            summary = "Lists an account's movements from the movements projection",
            description = "Lists the movements of a posting account of the organization, newest first: each is a line"
                    + " of an entry on the account, with the account's balance on its normal side after it. They come"
                    + " from the movements projection, which follows the ledger's events; `projection` says how up to"
                    + " date it is for the account. GET /entries reads the journal entries themselves.")
    @ApiProblems({"account-not-found"})
    @GetMapping
    @RequiresPermission(Permission.ENTRIES_VIEW)
    public MovementPageResponse list(
            ActiveOrganization active,
            @Parameter(description = "The account's identifier; the account must be a posting account.") @PathVariable
                    UUID accountId,
            @Parameter(description = "The start of the period, included; it must come before `to`.")
                    @RequestParam(required = false)
                    String from,
            @Parameter(description = "The end of the period, excluded.") @RequestParam(required = false) String to,
            @Parameter(description = "The `nextCursor` of the previous page; left out for the first page.")
                    @RequestParam(required = false)
                    String cursor,
            @Parameter(description = "The page size, from 1 to 200; 50 when left out.")
                    @RequestParam(defaultValue = "50")
                    int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        Movement after = cursor == null || cursor.isBlank() ? null : decode(cursor);
        MovementPage page = queries.page(
                active,
                accountId,
                instant("from", from),
                instant("to", to),
                after == null ? null : after.entryId(),
                after == null ? null : after.lineNumber(),
                limit);
        return new MovementPageResponse(
                page.account().id(),
                page.account().currency(),
                page.account().type().normalSide().code(),
                page.items().stream().map(MovementResponse::of).toList(),
                page.more() ? encode(page.last()) : null,
                ProjectionResponse.of(page.projection()));
    }

    /** The summary of [from, to): from the account's first movement when {@code from} is absent, until now when {@code to} is. */
    @Operation(
            summary = "Summarizes an account's movements in a period",
            description = "Summarizes the movements of a posting account of the organization in a period: its balance"
                    + " on its normal side before the period, its debits and credits within it, its balance at the"
                    + " end and how many movements the period holds. The figures come from the movements projection;"
                    + " `projection` says how up to date it is for the account.")
    @ApiProblems({"account-not-found"})
    @GetMapping("/summary")
    @RequiresPermission(Permission.ENTRIES_VIEW)
    public MovementSummaryResponse summary(
            ActiveOrganization active,
            @Parameter(description = "The account's identifier; the account must be a posting account.") @PathVariable
                    UUID accountId,
            @Parameter(
                            description = "The start of the period, included; left out, the period starts at the"
                                    + " account's first movement. It must come before `to`, or before the time of the"
                                    + " request when `to` is left out.")
                    @RequestParam(required = false)
                    String from,
            @Parameter(
                            description = "The end of the period, excluded; left out, the period ends at the time of"
                                    + " the request.")
                    @RequestParam(required = false)
                    String to) {
        PeriodSummary summary = queries.summary(active, accountId, instant("from", from), instant("to", to));
        return new MovementSummaryResponse(
                summary.account().id(),
                summary.account().currency(),
                summary.account().type().normalSide().code(),
                summary.from(),
                summary.to(),
                summary.openingBalance(),
                summary.debits(),
                summary.credits(),
                summary.closingBalance(),
                summary.movements(),
                ProjectionResponse.of(summary.projection()));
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
