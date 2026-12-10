package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.NewLine;
import com.iamcesarcuellar.ledger.ledger.internal.EntryFilter;
import com.iamcesarcuellar.ledger.ledger.internal.EntryService;
import com.iamcesarcuellar.ledger.ledger.internal.EntryService.EntryDetail;
import com.iamcesarcuellar.ledger.ledger.internal.EntryService.EntryPage;
import com.iamcesarcuellar.ledger.ledger.web.LedgerRequests.CreateEntryRequest;
import com.iamcesarcuellar.ledger.ledger.web.LedgerRequests.ReverseEntryRequest;
import com.iamcesarcuellar.ledger.ledger.web.LedgerResponses.EntryPageResponse;
import com.iamcesarcuellar.ledger.ledger.web.LedgerResponses.EntryResponse;
import com.iamcesarcuellar.ledger.ledger.web.LedgerResponses.EntrySummaryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Journal entries of the active organization. Recording and reversing move money, so both require an
 * Idempotency-Key: a retry with the same key answers the first response again and records nothing.
 */
@RestController
@RequestMapping("/api/v1/entries")
public class EntryController {

    private static final int MAX_LIMIT = 200;

    private final EntryService entries;
    private final Idempotency idempotency;

    public EntryController(EntryService entries, Idempotency idempotency) {
        this.entries = entries;
        this.idempotency = idempotency;
    }

    /** Records a manual entry. */
    @Operation(
            summary = "Records a manual journal entry",
            description = "Records a manual entry of 2 to 100 lines on active posting accounts of the organization."
                    + " In each currency the debits must equal the credits, and the entry may not take the available"
                    + " balance of a `non_negative` account below zero. An entry is never changed: a reversal undoes"
                    + " it. Answers 201 with the recorded entry, its T accounts and its checks.")
    @ApiProblems({
        "too-few-lines",
        "too-many-lines",
        "amount-out-of-range",
        "entry-unbalanced",
        "unknown-account",
        "not-a-posting-account",
        "account-closed",
        "currency-mismatch",
        "insufficient-funds"
    })
    @ApiResponse(
            responseCode = "201",
            description = "Created",
            useReturnTypeSchema = true,
            headers = @Header(name = "Location", description = "The path the created resource is read at."))
    @PostMapping
    @RequiresPermission(Permission.ENTRIES_RECORD)
    public ResponseEntity<EntryResponse> create(
            ActiveOrganization active,
            @IdempotencyKey.Required IdempotencyKey idempotencyKey,
            @Valid @RequestBody CreateEntryRequest body) {
        List<NewLine> lines = body.lines().stream()
                .map(line -> new NewLine(
                        line.accountId(),
                        line.side(),
                        line.amount(),
                        line.currency().strip().toUpperCase(Locale.ROOT)))
                .toList();
        return idempotency.execute(
                idempotencyKey,
                IdempotencyScope.organization(active.organizationId()),
                active.actorId(),
                () -> created(entries.recordManual(active, body.description(), lines)));
    }

    /**
     * Newest first, paged by cursor. Filters combine: {@code accountId} (entries with a line on that account), {@code kind}
     * (one of the entry kinds), {@code from} (inclusive) and {@code to} (exclusive), instants in ISO 8601 such as
     * 2026-11-26T05:00:00Z, {@code originType} and {@code originId} (the operation an entry comes from, such as
     * {@code payout} and its identifier), {@code recordedByKind} (person, token or system) and {@code recordedBy} (one
     * actor's identifier). Each entry says the seal that holds it ({@code sealNumber}, absent while it waits).
     */
    @Operation(
            summary = "Lists the organization's journal entries",
            description = "Lists the organization's entries, newest first, each with its totals per currency but"
                    + " without its lines. The filters combine: an entry must match every filter given.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.ENTRIES_VIEW)
    public EntryPageResponse list(
            ActiveOrganization active,
            @Parameter(description = "Only the entries with a line on this account.") @RequestParam(required = false)
                    UUID accountId,
            @Parameter(
                            description = "Only the entries of this kind. `manual`: recorded by hand through the API;"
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
                            schema =
                                    @Schema(
                                            type = "string",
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
                                            }))
                    @RequestParam(required = false)
                    String kind,
            @Parameter(
                            description = "The start of the period, included; it must come before `to`. Only the"
                                    + " entries recorded in the period are listed.")
                    @RequestParam(required = false)
                    Instant from,
            @Parameter(description = "The end of the period, excluded.") @RequestParam(required = false) Instant to,
            @Parameter(
                            description = "Only the entries that come from an operation of this type, in lowercase"
                                    + " words joined by underscores, such as `payout`.",
                            schema = @Schema(type = "string", pattern = "^[a-z]+(_[a-z]+)*$"))
                    @RequestParam(required = false)
                    String originType,
            @Parameter(description = "Only the entries that come from the operation with this identifier.")
                    @RequestParam(required = false)
                    UUID originId,
            @Parameter(
                            description = "Only the entries recorded by this kind of actor. `person`: a person signed"
                                    + " in; `token`: an API token of the organization; `system`: the system itself.",
                            schema =
                                    @Schema(
                                            type = "string",
                                            allowableValues = {"person", "token", "system"}))
                    @RequestParam(required = false)
                    String recordedByKind,
            @Parameter(
                            description = "Only the entries recorded by this actor: a person's or an API token's"
                                    + " identifier, or `00000000-0000-0000-0000-000000000000` for the system.")
                    @RequestParam(required = false)
                    UUID recordedBy,
            @Parameter(description = "The `nextCursor` of the previous page; left out for the first page.")
                    @RequestParam(required = false)
                    String cursor,
            @Parameter(description = "The page size, from 1 to 200; 50 when left out.")
                    @RequestParam(defaultValue = "50")
                    int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        CommonProblems.requirePeriod(from, to);
        if (originType != null && !originType.isBlank() && !originType.strip().matches("[a-z]+(_[a-z]+)*")) {
            throw CommonProblems.invalidParameter("originType", "The value of originType is not an origin type.");
        }
        EntryFilter filter = new EntryFilter(
                accountId,
                kind(kind),
                from,
                to,
                originType == null || originType.isBlank() ? null : originType.strip(),
                originId,
                actorKind(recordedByKind),
                recordedBy);
        UUID after = cursor == null || cursor.isBlank() ? null : PageCursor.decode(cursor);
        EntryPage page = entries.list(active, filter, after, limit);
        return new EntryPageResponse(
                page.items().stream().map(EntrySummaryResponse::of).toList(),
                page.nextAfter() == null ? null : PageCursor.encode(page.nextAfter()));
    }

    @Operation(
            summary = "Reads a journal entry with its lines and T accounts",
            description = "Reads one entry of the organization with its lines, the accounts they move as they are"
                    + " now, its T accounts and its check of debits and credits per currency. It also says whether"
                    + " the entry can be reversed through the API, and which seal holds it.")
    @ApiProblems({"entry-not-found"})
    @GetMapping("/{entryId}")
    @RequiresPermission(Permission.ENTRIES_VIEW)
    public EntryResponse get(
            ActiveOrganization active, @Parameter(description = "The entry's identifier.") @PathVariable UUID entryId) {
        return EntryResponse.of(entries.get(active, entryId));
    }

    /**
     * The trail of one or several operations (ADR 118): every entry whose origin is one of the {@code origin} parameters,
     * each {@code type:identifier} (such as {@code payout:01a2...} or {@code hold:01a2...}), at most 20, in the order they
     * were recorded, each with its T accounts, and the net effect of them all on every account they touch.
     */
    @Operation(
            summary = "Reads the trail of entries of one or several operations",
            description = "Reads, in one snapshot, every entry that comes from the operations named, in recording"
                    + " order, each with its lines and T accounts; then their net effect on every account they touch"
                    + " and their debits and credits per currency. An operation with no entry adds nothing. To"
                    + " follow a payment, name the payment, its return, and the holds of its return and refunds.")
    @ApiProblems({})
    @GetMapping("/trail")
    @RequiresPermission(Permission.ENTRIES_VIEW)
    public LedgerResponses.TrailResponse trail(
            ActiveOrganization active,
            @Parameter(
                            description = "An operation whose entries to read, as `type:identifier`, such as"
                                    + " `payout:<identifier>` or `hold:<identifier>`; the type is in lowercase words"
                                    + " joined by underscores. Repeat the parameter to name several, from 1 to 20.")
                    @RequestParam
                    List<String> origin) {
        if (origin.isEmpty() || origin.size() > EntryService.TRAIL_ORIGINS) {
            throw CommonProblems.invalidParameter(
                    "origin", "A trail names from 1 to " + EntryService.TRAIL_ORIGINS + " operations.");
        }
        List<com.iamcesarcuellar.ledger.ledger.Origin> origins = new java.util.ArrayList<>();
        for (String value : origin) {
            int colon = value.indexOf(':');
            String type = colon < 0 ? "" : value.substring(0, colon).strip();
            if (!type.matches("[a-z]+(_[a-z]+)*")) {
                throw CommonProblems.invalidParameter(
                        "origin", "Each origin is a type and an identifier: type:identifier.");
            }
            try {
                origins.add(new com.iamcesarcuellar.ledger.ledger.Origin(
                        type, UUID.fromString(value.substring(colon + 1).strip())));
            } catch (IllegalArgumentException malformed) {
                throw CommonProblems.invalidParameter(
                        "origin", "Each origin is a type and an identifier: type:identifier.");
            }
        }
        return LedgerResponses.TrailResponse.of(entries.trail(active, origins));
    }

    /**
     * Records the reversal of an entry: the same lines with their sides swapped, linked to it. An entry that an
     * operation recorded (a payment's, a return's, the capture of a hold that comes from an operation) is undone only
     * by that operation: 409 entry-from-operation.
     */
    @Operation(
            summary = "Reverses a journal entry",
            description = "Records a reversal: a new entry with the original's lines on their opposite sides, linked"
                    + " to the original through `reverses` and `reversedBy`; the original is never changed. An entry"
                    + " is reversed once, a reversal is not reversed, and an entry an operation recorded is undone"
                    + " only by that operation. The body may be left out. Answers 201 with the reversal.")
    @ApiProblems({
        "entry-not-found",
        "entry-from-operation",
        "reversal-not-reversible",
        "entry-already-reversed",
        "account-closed",
        "insufficient-funds",
        "amount-out-of-range"
    })
    @ApiResponse(
            responseCode = "201",
            description = "Created",
            useReturnTypeSchema = true,
            headers = @Header(name = "Location", description = "The path the created resource is read at."))
    @PostMapping("/{entryId}/reverse")
    @RequiresPermission(Permission.ENTRIES_RECORD)
    public ResponseEntity<EntryResponse> reverse(
            ActiveOrganization active,
            @Parameter(description = "The entry's identifier.") @PathVariable UUID entryId,
            @IdempotencyKey.Required IdempotencyKey idempotencyKey,
            @Valid @RequestBody(required = false) ReverseEntryRequest body) {
        String description = body == null ? null : body.description();
        return idempotency.execute(
                idempotencyKey,
                IdempotencyScope.organization(active.organizationId()),
                active.actorId(),
                () -> created(entries.reverse(active, entryId, description)));
    }

    private static ResponseEntity<EntryResponse> created(EntryDetail detail) {
        return ResponseEntity.created(
                        URI.create("/api/v1/entries/" + detail.entry().id()))
                .body(EntryResponse.of(detail));
    }

    private static com.iamcesarcuellar.ledger.common.ids.ActorKind actorKind(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        for (com.iamcesarcuellar.ledger.common.ids.ActorKind kind :
                com.iamcesarcuellar.ledger.common.ids.ActorKind.values()) {
            if (kind.code().equals(value.strip())) {
                return kind;
            }
        }
        throw CommonProblems.invalidParameter(
                "recordedByKind", "The value of recordedByKind is person, token or system.");
    }

    private static EntryKind kind(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return EntryKind.fromCode(value.strip());
        } catch (IllegalArgumentException unknown) {
            throw CommonProblems.invalidParameter("kind", "The value of kind is not one of the documented codes.");
        }
    }
}
