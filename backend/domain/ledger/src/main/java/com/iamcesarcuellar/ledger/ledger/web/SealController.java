package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.common.ids.ActorKind;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.ledger.Seals;
import com.iamcesarcuellar.ledger.ledger.internal.SealQueries;
import com.iamcesarcuellar.ledger.ledger.internal.SealQueries.SealPage;
import com.iamcesarcuellar.ledger.ledger.internal.SealQueries.Status;
import com.iamcesarcuellar.ledger.ledger.internal.SealRepository.StoredSeal;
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
            long number,
            int formatVersion,
            Instant sealedAt,
            UUID sealedBy,
            ActorKind sealedByKind,
            int entryCount,
            int lineCount,
            UUID firstEntryId,
            UUID lastEntryId,
            List<Seals.Total> totals,
            String entriesSha256,
            String previousSha256,
            String sha256,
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

    /** {@code nextBefore} is absent on the last page; pass it as {@code before} to get the next one. */
    public record SealPageResponse(List<SealResponse> items, Long nextBefore) {}

    /**
     * What waits for a seal (entries, their lines, the oldest's instant and age) and the head of the chain: its last
     * number (0 before the first seal), when it was made and its fingerprint.
     */
    public record SealStatusResponse(
            long waitingEntries,
            long waitingLines,
            Instant oldestWaitingAt,
            Long oldestWaitingSeconds,
            long lastNumber,
            Instant lastSealedAt,
            String lastSha256,
            Instant checkedAt) {}

    /** The seals made now (none when nothing waited) and what waits after them. */
    public record SealNowResponse(List<SealResponse> created, long waitingEntries) {}

    private final SealQueries seals;
    private final Clock clock;

    public SealController(SealQueries seals, Clock clock) {
        this.seals = seals;
        this.clock = clock;
    }

    /** The organization's seals, newest first; {@code before} a number to page further back. */
    @GetMapping
    @RequiresPermission(Permission.SEALS_VIEW)
    public SealPageResponse list(
            ActiveOrganization active,
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "50") int limit) {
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
    @GetMapping("/{number}")
    @RequiresPermission(Permission.SEALS_VIEW)
    public SealResponse get(ActiveOrganization active, @PathVariable long number) {
        return SealResponse.of(seals.find(active, number), seals.totals(active, number), true);
    }

    /** Seals now the entries that wait, in seals of at most the configured size; nothing when nothing waits. */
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
    @GetMapping("/verification")
    @RequiresPermission(Permission.SEALS_MANAGE)
    public Seals.Verification verify(ActiveOrganization active) {
        return seals.verify(active);
    }

    private static String hex(byte[] bytes) {
        return bytes == null ? null : HexFormat.of().formatHex(bytes);
    }
}
