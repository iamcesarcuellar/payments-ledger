package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.ledger.LedgerProblems;
import com.iamcesarcuellar.ledger.ledger.Seals;
import com.iamcesarcuellar.ledger.ledger.internal.SealRepository.Head;
import com.iamcesarcuellar.ledger.ledger.internal.SealRepository.StoredSeal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * The seals of the active organization through the API (ADR 106, 109): every role sees them and what waits for one;
 * owners and admins (seals.manage) seal now and verify.
 */
@Service
public class SealQueries {

    /** A page of seals, newest first, each with its totals. */
    public record SealPage(List<StoredSeal> seals, Map<Long, List<Seals.Total>> totals, Long nextBefore) {}

    /** What waits for a seal, and the head of the chain (number 0 when it has no seal yet). */
    public record Status(Seals.Waiting waiting, Head head) {}

    private final SealService seals;

    public SealQueries(SealService seals) {
        this.seals = seals;
    }

    public SealPage page(ActiveOrganization active, Long before, int limit) {
        active.require(Permission.SEALS_VIEW);
        List<StoredSeal> page = seals.page(active.organizationId(), before, limit + 1);
        boolean more = page.size() > limit;
        List<StoredSeal> items = more ? page.subList(0, limit) : page;
        return new SealPage(
                items,
                seals.totals(
                        active.organizationId(),
                        items.stream().map(StoredSeal::number).toList()),
                more ? items.getLast().number() : null);
    }

    public StoredSeal find(ActiveOrganization active, long number) {
        active.require(Permission.SEALS_VIEW);
        return seals.find(active.organizationId(), number).orElseThrow(LedgerProblems::sealNotFound);
    }

    public List<Seals.Total> totals(ActiveOrganization active, long number) {
        active.require(Permission.SEALS_VIEW);
        return seals.totals(active.organizationId(), List.of(number)).getOrDefault(number, List.of());
    }

    public Status status(ActiveOrganization active) {
        active.require(Permission.SEALS_VIEW);
        Optional<Head> head = seals.head(active.organizationId());
        return new Status(seals.waiting(active.organizationId()), head.orElse(new Head(0, null, null)));
    }

    /** The seals one call made and how many entries still wait after it. */
    public record SealedNow(List<Seals.Seal> created, long waitingEntries) {}

    /**
     * Seals now what waits, as the caller (a person or a token): no seal when nothing waits. What still waits is part of
     * the answer and needs no other permission: a caller who may seal but not view gets the whole answer.
     */
    public SealedNow sealNow(ActiveOrganization active) {
        active.require(Permission.SEALS_MANAGE);
        List<Seals.Seal> created = seals.sealPending(active.organizationId(), active.actorId());
        return new SealedNow(created, seals.waiting(active.organizationId()).entries());
    }

    public Seals.Verification verify(ActiveOrganization active) {
        active.require(Permission.SEALS_MANAGE);
        return seals.verify(active.organizationId());
    }

    public UUID organizationOf(ActiveOrganization active) {
        return active.organizationId();
    }
}
