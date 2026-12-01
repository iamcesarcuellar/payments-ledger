package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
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
    @GetMapping
    @RequiresPermission(Permission.ENTRIES_VIEW)
    public EntryPageResponse list(
            ActiveOrganization active,
            @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) String originType,
            @RequestParam(required = false) UUID originId,
            @RequestParam(required = false) String recordedByKind,
            @RequestParam(required = false) UUID recordedBy,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit) {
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

    @GetMapping("/{entryId}")
    @RequiresPermission(Permission.ENTRIES_VIEW)
    public EntryResponse get(ActiveOrganization active, @PathVariable UUID entryId) {
        return EntryResponse.of(entries.get(active, entryId));
    }

    /**
     * The trail of one or several operations (ADR 118): every entry whose origin is one of the {@code origin} parameters,
     * each {@code type:identifier} (such as {@code payout:01a2...} or {@code hold:01a2...}), at most 20, in the order they
     * were recorded, each with its T accounts, and the net effect of them all on every account they touch.
     */
    @GetMapping("/trail")
    @RequiresPermission(Permission.ENTRIES_VIEW)
    public LedgerResponses.TrailResponse trail(ActiveOrganization active, @RequestParam List<String> origin) {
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
    @PostMapping("/{entryId}/reverse")
    @RequiresPermission(Permission.ENTRIES_RECORD)
    public ResponseEntity<EntryResponse> reverse(
            ActiveOrganization active,
            @PathVariable UUID entryId,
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
