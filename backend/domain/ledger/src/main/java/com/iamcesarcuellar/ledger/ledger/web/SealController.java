package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.common.ids.ActorKind;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.ledger.Seals;
import com.iamcesarcuellar.ledger.ledger.internal.SealQueries;
import com.iamcesarcuellar.ledger.ledger.internal.SealQueries.SealPage;
import com.iamcesarcuellar.ledger.ledger.internal.SealQueries.Status;
import com.iamcesarcuellar.ledger.ledger.internal.SealRepository.StoredSeal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The sealed ledger of the active organization (ADR 106 to 109). Every entry ends in one seal, and only in one; each seal
 * keeps the digest of its entries and a fingerprint chained to the seal before it. It leaves evidence of alteration: it
 * shows later that a sealed entry did not change. It does not prevent changing it, it is no digital signature, it carries
 * no third party's timestamp nor any external anchor, and it does not detect someone who controls the database, rewrites
 * the whole chain and is not faced with a copy of the last fingerprint.
 */
@RestController
@RequestMapping("/api/v1/seals")
public class SealController {

    private static final int MAX_LIMIT = 200;

    /** A seal: its number, what it covers, its totals by currency and its fingerprints in hexadecimal SHA-256. */
    public record SealResponse(
            @Schema(description = "The seal's number in the organization: consecutive, from 1.")
            long number,

            @Schema(
                    description = "The version of the fixed text form of entries and seals that the "
                            + "fingerprints are computed over; 1 is the only version.")
            int formatVersion,

            @Schema(description = "When the seal was made; never before the seal before it.")
            Instant sealedAt,

            @Schema(
                    description = "Who made the seal: a member's identifier, an API token's, or the nil UUID "
                            + "for the system's scheduled sealing.")
            UUID sealedBy,

            @Schema(
                    description = "The kind of actor that made the seal. `person`: a member signed in to the "
                            + "panel; `token`: an API token of the organization; `system`: the system's "
                            + "scheduled sealing.")
            ActorKind sealedByKind,

            @Schema(description = "How many entries the seal holds, from 1 to 5,000.")
            int entryCount,

            @Schema(description = "How many lines those entries have, at least two per entry.")
            int lineCount,

            @Schema(description = "The identifier of the seal's first entry, in identifier order.")
            UUID firstEntryId,

            @Schema(description = "The identifier of the seal's last entry, in identifier order.")
            UUID lastEntryId,

            @Schema(description = "The seal's totals, one per currency its entries move, by currency code.")
            List<Seals.Total> totals,

            @Schema(
                    description = "The SHA-256 of the digests of the seal's entries, taken in identifier "
                            + "order, in hexadecimal. Each digest is the SHA-256 of the entry's fixed text "
                            + "form: every field and every line.")
            String entriesSha256,

            @Schema(description = "The `sha256` of the seal before, in hexadecimal; null for seal 1.")
            String previousSha256,

            @Schema(
                    description = "The seal's chained fingerprint, in hexadecimal: the SHA-256 of the seal's "
                            + "fixed text form, which holds its fields, its totals, `entriesSha256` and "
                            + "`previousSha256`.")
            String sha256,

            @Schema(
                    description = "The identifiers of the seal's entries, in identifier order. Only when one "
                            + "seal is read by its number; null in a list of seals and in the answer of "
                            + "sealing now.")
            List<UUID> entryIds) {

        static SealResponse of(StoredSeal seal, List<Seals.Total> totals, boolean withEntries) {
            return new SealResponse(
                    seal.number(),
                    seal.formatVersion(),
                    seal.sealedAt(),
                    seal.sealedBy(),
                    Actors.kindOf(seal.sealedBy()),
                    seal.entryCount(),
                    seal.lineCount(),
                    seal.firstEntryId(),
                    seal.lastEntryId(),
                    totals,
                    hex(seal.entriesSha256()),
                    hex(seal.previousSha256()),
                    hex(seal.chainSha256()),
                    withEntries ? seal.entryIds() : null);
        }

        static SealResponse of(Seals.Seal seal) {
            return new SealResponse(
                    seal.number(),
                    seal.formatVersion(),
                    seal.sealedAt(),
                    seal.sealedBy(),
                    Actors.kindOf(seal.sealedBy()),
                    seal.entryCount(),
                    seal.lineCount(),
                    seal.firstEntryId(),
                    seal.lastEntryId(),
                    seal.totals(),
                    seal.entriesSha256(),
                    seal.previousSha256(),
                    seal.sha256(),
                    null);
        }
    }

    /** {@code nextBefore} is null on the last page; pass it as {@code before} to get the next one. */
    public record SealPageResponse(
            @Schema(description = "The page's seals, newest first, without the identifiers of their entries.")
            List<SealResponse> items,

            @Schema(
                    description = "The `number` of the page's last seal, passed back as `before` for the next "
                            + "page; null on the last page.")
            Long nextBefore) {}

    /**
     * What waits for a seal (entries, their lines, the oldest's instant and age) and the head of the chain: its last
     * number (0 before the first seal), when it was made and its fingerprint.
     */
    public record SealStatusResponse(
            @Schema(description = "How many of the organization's entries no seal holds yet.")
            long waitingEntries,

            @Schema(description = "How many lines those entries have.")
            long waitingLines,

            @Schema(description = "When the oldest of those entries was recorded; null when no entry waits.")
            Instant oldestWaitingAt,

            @Schema(
                    description = "How long the oldest of those entries has waited, in whole seconds, never "
                            + "below 0; null when no entry waits.")
            Long oldestWaitingSeconds,

            @Schema(description = "The number of the organization's last seal; 0 before the first seal.")
            long lastNumber,

            @Schema(description = "When the last seal was made; null before the first seal.")
            Instant lastSealedAt,

            @Schema(description = "The last seal's chained fingerprint, in hexadecimal; null before the first seal.")
            String lastSha256,

            @Schema(description = "When these figures were read.")
            Instant checkedAt) {}

    /** The seals made now (none when nothing waited) and what waits after them. */
    public record SealNowResponse(
            @Schema(
                    description = "The seals this call made, oldest first, without the identifiers of their "
                            + "entries; empty when nothing waited.")
            List<SealResponse> created,

            @Schema(description = "How many of the organization's entries still wait for a seal after this call.")
            long waitingEntries) {}

    private final SealQueries seals;
    private final Clock clock;

    public SealController(SealQueries seals, Clock clock) {
        this.seals = seals;
        this.clock = clock;
    }

    /** The organization's seals, newest first; {@code before} a number to page further back. */
    @Operation(
            summary = "Lists the organization's seals",
            description = "Reads the organization's seals, each with its totals by currency and its fingerprints, "
                    + "without the identifiers of its entries.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.SEALS_VIEW)
    public SealPageResponse list(
            ActiveOrganization active,
            @Parameter(
                            description = "Only the seals numbered below this one: the `nextBefore` of the previous "
                                    + "page; left out for the first page.")
                    @RequestParam(required = false)
                    Long before,
            @Parameter(description = "The page size, from 1 to 200; 50 when left out.")
                    @RequestParam(defaultValue = "50")
                    int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        SealPage page = seals.page(active, before, limit);
        return new SealPageResponse(
                page.seals().stream()
                        .map(seal -> SealResponse.of(seal, page.totals().getOrDefault(seal.number(), List.of()), false))
                        .toList(),
                page.nextBefore());
    }

    @Operation(
            summary = "Reads what waits for a seal and the head of the chain",
            description = "Reads how many of the organization's entries no seal holds yet and how long the oldest of "
                    + "them has waited, with the number, the instant and the fingerprint of the last seal. It seals "
                    + "nothing.")
    @ApiProblems({})
    @GetMapping("/status")
    @RequiresPermission(Permission.SEALS_VIEW)
    public SealStatusResponse status(ActiveOrganization active) {
        Status status = seals.status(active);
        Instant now = clock.instant();
        Instant oldest = status.waiting().oldestRecordedAt();
        return new SealStatusResponse(
                status.waiting().entries(),
                status.waiting().lines(),
                oldest,
                oldest == null
                        ? null
                        : Math.max(0, Duration.between(oldest, now).toSeconds()),
                status.head().lastNumber(),
                status.head().lastSealedAt(),
                hex(status.head().lastSha256()),
                now);
    }

    /** One seal with the identifiers of its entries, in order. */
    @Operation(
            summary = "Reads a seal with its entries",
            description = "Reads one seal of the organization by its number, with its totals, its fingerprints and "
                    + "the identifiers of its entries.")
    @ApiProblems({"seal-not-found"})
    @GetMapping("/{number}")
    @RequiresPermission(Permission.SEALS_VIEW)
    public SealResponse get(
            ActiveOrganization active,
            @Parameter(description = "The seal's number in the organization, from 1.") @PathVariable long number) {
        return SealResponse.of(seals.find(active, number), seals.totals(active, number), true);
    }

    /** Seals now the entries that wait, in seals of at most the configured size; nothing when nothing waits. */
    @Operation(
            summary = "Seals the entries that wait now",
            description = "Seals the organization's entries that no seal holds yet, oldest identifier first, without "
                    + "waiting for the scheduled sealing. Each seal is made in a transaction of its own and "
                    + "holds at most the configured number of entries (1,000 unless configured otherwise); one call "
                    + "makes at most 50 seals. When nothing waits, it makes none. It takes no lock that a payment, a "
                    + "payout or an entry waits for.")
    @ApiProblems({})
    @PostMapping
    @RequiresPermission(Permission.SEALS_MANAGE)
    public SealNowResponse sealNow(ActiveOrganization active) {
        SealQueries.SealedNow sealed = seals.sealNow(active);
        return new SealNowResponse(
                sealed.created().stream().map(SealResponse::of).toList(), sealed.waitingEntries());
    }

    /**
     * Recomputes the organization's chain from its entries as they are now: intact, or the first seal that does not
     * match and what changed, is missing or is extra.
     */
    @Operation(
            summary = "Verifies the organization's chain of seals",
            description = "Recomputes every seal of the organization, in one snapshot, from its entries as they are "
                    + "now: each entry's digest, each seal's fingerprints, the numbers and links of the chain, the "
                    + "totals, and which entries the ledger places in each seal. The answer says whether the chain is "
                    + "intact, what does not match, the entries sealed late, and what waits for a seal. It changes "
                    + "nothing. It finds a sealed entry that no longer matches its seal; it does not prevent the "
                    + "change, it is no digital signature, and it does not detect a rewrite of the whole chain.")
    @ApiProblems({})
    @GetMapping("/verification")
    @RequiresPermission(Permission.SEALS_MANAGE)
    public Seals.Verification verify(ActiveOrganization active) {
        return seals.verify(active);
    }

    private static String hex(byte[] bytes) {
        return bytes == null ? null : HexFormat.of().formatHex(bytes);
    }
}
