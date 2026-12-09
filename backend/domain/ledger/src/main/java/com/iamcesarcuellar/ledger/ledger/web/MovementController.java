package com.iamcesarcuellar.ledger.ledger.web;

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
            UUID entryId,
            int lineNumber,
            String entryKind,
            OriginResponse origin,
            UUID reverses,
            String side,
            long amount,
            String currency,
            Instant recordedAt,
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
    public record OriginResponse(String type, UUID id) {}

    /**
     * How up to date the projection is for this account: {@code complete} when it shows every movement the ledger had at
     * {@code checkedAt}; otherwise it shows every movement recorded before {@code upToDate}. {@code status} is
     * {@code ready}, or {@code rebuilding} while it is read again from the start of its topic. Named apart from the
     * projections of the system's health, whose schema has other members (ADR 286).
     */
    @Schema(name = "MovementProjectionResponse")
    public record ProjectionResponse(String status, boolean complete, Instant upToDate, Instant checkedAt) {

        static ProjectionResponse of(Freshness freshness) {
            return new ProjectionResponse(
                    freshness.status(), freshness.complete(), freshness.upToDate(), freshness.checkedAt());
        }
    }

    public record MovementPageResponse(
            UUID accountId,
            String currency,
            String normalSide,
            List<MovementResponse> items,
            String nextCursor,
            ProjectionResponse projection) {}

    /** What moved the account in [from, to): balances on its normal side, debits and credits in minor units. */
    public record MovementSummaryResponse(
            UUID accountId,
            String currency,
            String normalSide,
            Instant from,
            Instant to,
            long openingBalance,
            long debits,
            long credits,
            long closingBalance,
            long movements,
            ProjectionResponse projection) {}

    private final MovementQueries queries;

    public MovementController(MovementQueries queries) {
        this.queries = queries;
    }

    /** Newest first, paged by cursor; {@code from} and {@code to} (instants, the end excluded) narrow it to a period. */
    @GetMapping
    @RequiresPermission(Permission.ENTRIES_VIEW)
    public MovementPageResponse list(
            ActiveOrganization active,
            @PathVariable UUID accountId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit) {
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
    @GetMapping("/summary")
    @RequiresPermission(Permission.ENTRIES_VIEW)
    public MovementSummaryResponse summary(
            ActiveOrganization active,
            @PathVariable UUID accountId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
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
