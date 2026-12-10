package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.ledger.HoldDestination;
import com.iamcesarcuellar.ledger.ledger.HoldStatus;
import com.iamcesarcuellar.ledger.ledger.internal.HoldFilter;
import com.iamcesarcuellar.ledger.ledger.internal.HoldService;
import com.iamcesarcuellar.ledger.ledger.internal.HoldService.CaptureHold;
import com.iamcesarcuellar.ledger.ledger.internal.HoldService.HoldDetail;
import com.iamcesarcuellar.ledger.ledger.internal.HoldService.HoldPage;
import com.iamcesarcuellar.ledger.ledger.internal.HoldService.PlaceHold;
import com.iamcesarcuellar.ledger.ledger.web.HoldRequests.CaptureHoldRequest;
import com.iamcesarcuellar.ledger.ledger.web.HoldRequests.CreateHoldRequest;
import com.iamcesarcuellar.ledger.ledger.web.HoldResponses.HoldPageResponse;
import com.iamcesarcuellar.ledger.ledger.web.HoldResponses.HoldResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Duration;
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
 * Holds of the active organization: money set aside on an account that may not go negative, until it is
 * captured, released or expires. Placing and capturing move money, so both require an Idempotency-Key;
 * releasing is idempotent by nature and takes none: releasing a released hold answers it as it is.
 */
@RestController
@RequestMapping("/api/v1/holds")
public class HoldController {

    private static final int MAX_LIMIT = 200;

    private final HoldService holds;
    private final Idempotency idempotency;

    public HoldController(HoldService holds, Idempotency idempotency) {
        this.holds = holds;
        this.idempotency = idempotency;
    }

    /** Places a hold: the account's balance stays, its available balance goes down by the amount. */
    @Operation(
            summary = "Places a hold on an account",
            description = "Sets an amount aside on an active posting account that may not go negative, in the "
                    + "account's currency. The account's balance stays the same and its available balance goes down "
                    + "by the amount, until the hold is captured, released or expires. No entry is recorded. Answers "
                    + "201 with the created hold.")
    @ApiProblems({
        "unknown-account",
        "account-takes-no-holds",
        "amount-out-of-range",
        "currency-mismatch",
        "hold-expiry-out-of-range",
        "insufficient-available-funds"
    })
    @ApiResponse(
            responseCode = "201",
            description = "Created",
            useReturnTypeSchema = true,
            headers = @Header(name = "Location", description = "The path the created resource is read at."))
    @PostMapping
    @RequiresPermission(Permission.HOLDS_MANAGE)
    public ResponseEntity<HoldResponse> create(
            ActiveOrganization active,
            @IdempotencyKey.Required IdempotencyKey idempotencyKey,
            @Valid @RequestBody CreateHoldRequest body) {
        PlaceHold request = new PlaceHold(
                body.accountId(),
                body.amount(),
                body.currency().strip().toUpperCase(Locale.ROOT),
                body.expiresIn() == null ? null : Duration.ofSeconds(body.expiresIn()),
                body.description());
        return idempotency.execute(
                idempotencyKey, IdempotencyScope.organization(active.organizationId()), active.actorId(), () -> {
                    HoldDetail hold = holds.place(active, request);
                    return ResponseEntity.created(
                                    URI.create("/api/v1/holds/" + hold.hold().id()))
                            .body(HoldResponse.of(hold));
                });
    }

    /**
     * Newest first, paged by cursor. Filters combine: {@code accountId} (holds on that account) and
     * {@code status} (active, captured, released, expired).
     */
    @Operation(
            summary = "Lists the organization's holds",
            description = "Reads the organization's holds, whatever their status, each with the account it is on as "
                    + "that account is now.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.HOLDS_VIEW)
    public HoldPageResponse list(
            ActiveOrganization active,
            @Parameter(description = "Only the holds on this account; holds on every account when left out.")
                    @RequestParam(required = false)
                    UUID accountId,
            @Parameter(
                            description = "Only the holds with this status; every status when left out. `active`: it "
                                    + "still sets its amount aside; `captured`: an entry took part or all of it, and "
                                    + "the rest is available again; `released`: its whole amount is available again; "
                                    + "`expired`: its expiry came first, and its whole amount is available again.",
                            schema =
                                    @Schema(
                                            type = "string",
                                            allowableValues = {"active", "captured", "released", "expired"}))
                    @RequestParam(required = false)
                    String status,
            @Parameter(description = "The `nextCursor` of the previous page; left out for the first page.")
                    @RequestParam(required = false)
                    String cursor,
            @Parameter(description = "The page size, from 1 to 200; 50 when left out.")
                    @RequestParam(defaultValue = "50")
                    int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        UUID after = cursor == null || cursor.isBlank() ? null : PageCursor.decode(cursor);
        HoldPage page = holds.list(active, new HoldFilter(accountId, status(status)), after, limit);
        return new HoldPageResponse(
                page.items().stream().map(HoldResponse::of).toList(),
                page.nextAfter() == null ? null : PageCursor.encode(page.nextAfter()));
    }

    @Operation(
            summary = "Reads a hold",
            description = "Reads one hold of the organization, with the account it is on as that account is now and, "
                    + "once the hold is resolved, when and by whom.")
    @ApiProblems({"hold-not-found"})
    @GetMapping("/{holdId}")
    @RequiresPermission(Permission.HOLDS_VIEW)
    public HoldResponse get(
            ActiveOrganization active, @Parameter(description = "The hold's identifier.") @PathVariable UUID holdId) {
        return HoldResponse.of(holds.get(active, holdId));
    }

    /**
     * Captures the hold, once and before its expiry: one entry moves the captured amount (all of the hold
     * when absent) from the held account to the destinations, and the rest of the hold is released. A hold that
     * comes from an operation (a return, a payment's release schedule) is captured only by it: 409 hold-from-operation.
     */
    @Operation(
            summary = "Captures a hold",
            description = "Captures an active hold before its expiry, once. One entry of kind `hold_capture` takes the "
                    + "captured amount out of the held account and puts it into the destinations, and the rest of the "
                    + "hold is available again. Without `amount`, the whole hold is captured. A hold that comes from "
                    + "an operation, such as a return or a payment's release schedule, is captured only by that "
                    + "operation. The answer is the captured hold, with the entry's identifier.")
    @ApiProblems({
        "hold-not-found",
        "hold-from-operation",
        "hold-expired",
        "hold-not-active",
        "amount-out-of-range",
        "capture-exceeds-hold",
        "capture-destinations-mismatch",
        "unknown-account",
        "not-a-posting-account",
        "account-closed",
        "currency-mismatch",
        "insufficient-funds"
    })
    @PostMapping("/{holdId}/capture")
    @RequiresPermission(Permission.HOLDS_MANAGE)
    public ResponseEntity<HoldResponse> capture(
            ActiveOrganization active,
            @Parameter(description = "The hold's identifier.") @PathVariable UUID holdId,
            @IdempotencyKey.Required IdempotencyKey idempotencyKey,
            @Valid @RequestBody CaptureHoldRequest body) {
        List<HoldDestination> destinations = body.destinations().stream()
                .map(destination -> new HoldDestination(destination.accountId(), destination.amount()))
                .toList();
        CaptureHold request = new CaptureHold(body.amount(), destinations, body.description());
        return idempotency.execute(
                idempotencyKey,
                IdempotencyScope.organization(active.organizationId()),
                active.actorId(),
                () -> ResponseEntity.ok(HoldResponse.of(holds.capture(active, holdId, request))));
    }

    /**
     * Releases the hold: its whole amount is available again. A released hold is answered as it is. A hold that comes
     * from an operation is released only by it, or at its expiry: 409 hold-from-operation.
     */
    @Operation(
            summary = "Releases a hold",
            description = "Releases an active hold: its whole amount is available again on the held account, and no "
                    + "entry is recorded. A hold that is already released is answered as it is. A hold that comes from "
                    + "an operation is released only by that operation, or expires.")
    @ApiProblems({"hold-not-found", "hold-from-operation", "hold-not-active"})
    @PostMapping("/{holdId}/release")
    @RequiresPermission(Permission.HOLDS_MANAGE)
    public HoldResponse release(
            ActiveOrganization active, @Parameter(description = "The hold's identifier.") @PathVariable UUID holdId) {
        return HoldResponse.of(holds.release(active, holdId));
    }

    private static HoldStatus status(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return HoldStatus.fromCode(value.strip());
        } catch (IllegalArgumentException unknown) {
            throw CommonProblems.invalidParameter("status", "The value of status is not one of the documented codes.");
        }
    }
}
