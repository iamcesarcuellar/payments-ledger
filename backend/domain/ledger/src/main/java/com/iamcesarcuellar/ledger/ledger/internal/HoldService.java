package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.accounts.AccountDirectory;
import com.iamcesarcuellar.ledger.accounts.AccountSummary;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.ledger.Hold;
import com.iamcesarcuellar.ledger.ledger.HoldCapture;
import com.iamcesarcuellar.ledger.ledger.HoldDestination;
import com.iamcesarcuellar.ledger.ledger.HoldProblems;
import com.iamcesarcuellar.ledger.ledger.Holds;
import com.iamcesarcuellar.ledger.ledger.NewHold;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Holds of the active organization, as the API offers them: holds placed, captured and released by hand go
 * through the same {@link Holds} entry point as every other module.
 */
@Service
public class HoldService {

    private final Holds holds;
    private final HoldRepository repository;
    private final AccountDirectory directory;

    public HoldService(Holds holds, HoldRepository repository, AccountDirectory directory) {
        this.holds = holds;
        this.repository = repository;
        this.directory = directory;
    }

    /** A hold with its account, as it is now. */
    public record HoldDetail(Hold hold, AccountSummary account) {}

    /** A page of holds and, when more remain, the identifier the next page starts after. */
    public record HoldPage(List<HoldDetail> items, UUID nextAfter) {}

    /** A hold to place by hand; without {@code expiresIn} it lasts {@link Holds#DEFAULT_EXPIRY}. */
    public record PlaceHold(UUID accountId, long amount, String currency, Duration expiresIn, String description) {}

    /** A capture by hand: all of the hold when {@code amount} is empty. */
    public record CaptureHold(Long amount, List<HoldDestination> destinations, String description) {}

    @Transactional
    public HoldDetail place(ActiveOrganization active, PlaceHold request) {
        active.require(Permission.HOLDS_MANAGE);
        return detail(
                active,
                holds.place(new NewHold(
                        active.organizationId(),
                        request.accountId(),
                        request.amount(),
                        request.currency(),
                        request.expiresIn(),
                        request.description(),
                        active.actorId(),
                        null)));
    }

    /** A capture by hand; a hold that comes from an operation is captured only by its module (ADR 57). */
    @Transactional
    public HoldDetail capture(ActiveOrganization active, UUID holdId, CaptureHold request) {
        active.require(Permission.HOLDS_MANAGE);
        refuseOperationHold(active.organizationId(), holdId);
        return detail(
                active,
                holds.capture(new HoldCapture(
                        active.organizationId(),
                        holdId,
                        request.amount(),
                        request.destinations(),
                        request.description(),
                        active.actorId())));
    }

    /** A release by hand; a hold that comes from an operation is released only by its module or at its expiry (ADR 57). */
    @Transactional
    public HoldDetail release(ActiveOrganization active, UUID holdId) {
        active.require(Permission.HOLDS_MANAGE);
        refuseOperationHold(active.organizationId(), holdId);
        return detail(active, holds.release(active.organizationId(), holdId, active.actorId()));
    }

    /** A hold's origin never changes, so it is read without a lock, before the entry point takes the hold's row. */
    private void refuseOperationHold(UUID organizationId, UUID holdId) {
        Hold hold = repository.find(organizationId, holdId).orElseThrow(HoldProblems::holdNotFound);
        if (hold.origin() != null) {
            throw HoldProblems.holdFromOperation(hold.id(), hold.origin());
        }
    }

    @Transactional(readOnly = true)
    public HoldDetail get(ActiveOrganization active, UUID holdId) {
        active.require(Permission.HOLDS_VIEW);
        return detail(active, repository.find(active.organizationId(), holdId).orElseThrow(HoldProblems::holdNotFound));
    }

    @Transactional(readOnly = true)
    public HoldPage list(ActiveOrganization active, HoldFilter filter, UUID after, int limit) {
        active.require(Permission.HOLDS_VIEW);
        List<Hold> rows = repository.page(active.organizationId(), filter, after, limit + 1);
        List<Hold> items = rows.size() <= limit ? rows : List.copyOf(rows.subList(0, limit));
        Map<UUID, AccountSummary> accounts = directory.find(
                active.organizationId(),
                items.stream().map(Hold::accountId).distinct().toList());
        return new HoldPage(
                items.stream()
                        .map(hold -> new HoldDetail(hold, accounts.get(hold.accountId())))
                        .toList(),
                rows.size() <= limit ? null : items.getLast().id());
    }

    private HoldDetail detail(ActiveOrganization active, Hold hold) {
        return new HoldDetail(
                hold,
                directory
                        .find(active.organizationId(), List.of(hold.accountId()))
                        .get(hold.accountId()));
    }
}
