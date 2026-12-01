package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.accounts.AccountDirectory;
import com.iamcesarcuellar.ledger.accounts.AccountSummary;
import com.iamcesarcuellar.ledger.accounts.NormalSide;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.problem.InvalidField;
import com.iamcesarcuellar.ledger.ledger.Entry;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Hold;
import com.iamcesarcuellar.ledger.ledger.HoldCapture;
import com.iamcesarcuellar.ledger.ledger.HoldDestination;
import com.iamcesarcuellar.ledger.ledger.HoldProblems;
import com.iamcesarcuellar.ledger.ledger.HoldProblems.NotHoldable;
import com.iamcesarcuellar.ledger.ledger.HoldStatus;
import com.iamcesarcuellar.ledger.ledger.Holds;
import com.iamcesarcuellar.ledger.ledger.LedgerProblems;
import com.iamcesarcuellar.ledger.ledger.Money;
import com.iamcesarcuellar.ledger.ledger.NewEntry;
import com.iamcesarcuellar.ledger.ledger.NewHold;
import com.iamcesarcuellar.ledger.ledger.NewLine;
import com.iamcesarcuellar.ledger.ledger.Origin;
import com.iamcesarcuellar.ledger.ledger.Side;
import com.iamcesarcuellar.ledger.ledger.internal.PostingService.HeldRelease;
import com.iamcesarcuellar.ledger.ledger.internal.PostingService.LinePointers;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Places, captures and releases holds: the {@link Holds} entry point of every module. Each operation is a
 * handful of short statements in the caller's transaction, in the lock order of ADR 44:
 *
 * <ul>
 *   <li>placing locks the account's balance (only if it may not go negative), reads the account after the
 *       lock, adds the hold to what the balance holds (the database refuses an available balance below
 *       zero) and writes the hold;</li>
 *   <li>capturing locks the hold's row, then, through the posting of its entry, every balance of the entry
 *       in account order before any of them moves; the line that takes the captured amount out of the held
 *       account (on the side that lowers its balance, ADR 33) and the release of the whole hold are one
 *       statement; then the hold is resolved;</li>
 *   <li>releasing locks the hold's row, then the held account's balance, and returns the hold's amount.</li>
 * </ul>
 */
@Service
public class HoldingService implements Holds {

    private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");
    /** One line of a capture's entry takes the money out of the held account; the others put it into the destinations. */
    private static final int MAX_DESTINATIONS = Money.MAX_LINES - 1;

    /** The lines of a capture's entry in its request: the held account's line is #/amount, the others #/destinations/n. */
    private static final LinePointers CAPTURE_LINES = new LinePointers() {
        @Override
        public String lines() {
            return "#/destinations";
        }

        @Override
        public String field(int index, String field) {
            if (index == 0) {
                return "amount".equals(field) ? "#/amount" : "#";
            }
            String destination = "#/destinations/" + (index - 1);
            if (field == null) {
                return destination;
            }
            // A destination names no currency of its own: a wrong currency is its account's.
            return destination + "/" + ("currency".equals(field) ? "accountId" : field);
        }
    };

    private final HoldRepository holds;
    private final BalanceRepository balances;
    private final AccountDirectory directory;
    private final PostingService posting;
    private final LedgerMetrics metrics;
    private final LedgerEvents events;
    private final ObservationRegistry observations;
    private final Clock clock;

    public HoldingService(
            HoldRepository holds,
            BalanceRepository balances,
            AccountDirectory directory,
            PostingService posting,
            LedgerMetrics metrics,
            LedgerEvents events,
            ObservationRegistry observations,
            Clock clock) {
        this.holds = holds;
        this.balances = balances;
        this.directory = directory;
        this.posting = posting;
        this.metrics = metrics;
        this.events = events;
        this.observations = observations;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Hold place(NewHold request) {
        return observed("place", "place hold", () -> {
            if (request.organizationId() == null || request.accountId() == null || request.createdBy() == null) {
                throw new IllegalArgumentException("A hold is placed on an account of an organization by someone");
            }
            String description = description(request.description());
            if (request.amount() < 1 || request.amount() > Money.MAX_AMOUNT) {
                throw LedgerProblems.amountOutOfRange("#/amount");
            }
            String currency =
                    request.currency() == null ? "" : request.currency().strip().toUpperCase(Locale.ROOT);
            if (!CURRENCY.matcher(currency).matches()) {
                throw CommonProblems.invalidRequest(List.of(new InvalidField(
                        "#/currency", "Pattern", "A currency is a three-letter ISO 4217 code, such as COP.")));
            }
            Duration expiresIn = request.expiresIn() == null ? DEFAULT_EXPIRY : request.expiresIn();
            if (expiresIn.compareTo(MIN_EXPIRY) < 0 || expiresIn.compareTo(MAX_EXPIRY) > 0) {
                throw HoldProblems.holdExpiryOutOfRange();
            }
            UUID organizationId = request.organizationId();
            Set<UUID> locked = balances.lockInPlace(organizationId, List.of(request.accountId()));
            AccountSummary account = holdable(
                    request.accountId(),
                    directory.find(organizationId, List.of(request.accountId())).get(request.accountId()),
                    locked,
                    currency);

            Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
            try {
                balances.addInPlace(account.id(), 0, 0, request.amount(), now);
            } catch (DataIntegrityViolationException refused) {
                String constraint = LedgerSql.refusedConstraint(refused);
                if ("balances_available_non_negative".equals(constraint) || "balances_held_range".equals(constraint)) {
                    throw HoldProblems.insufficientAvailableFunds(
                            account.id(), account.code(), currency, request.amount());
                }
                throw refused;
            }
            Hold hold = new Hold(
                    Ids.newId(now),
                    organizationId,
                    account.id(),
                    currency,
                    request.amount(),
                    HoldStatus.ACTIVE,
                    description,
                    now,
                    request.createdBy(),
                    now.plus(expiresIn),
                    request.origin(),
                    null,
                    null,
                    0,
                    null);
            holds.insert(hold);
            events.hold(hold);
            metrics.holdCreated(currency, request.origin());
            return hold;
        });
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Hold capture(HoldCapture request) {
        return observed("capture", "capture hold", () -> {
            if (request.capturedBy() == null) {
                throw new IllegalArgumentException("A hold is captured by someone");
            }
            Hold hold = holds.lockForUpdate(request.organizationId(), request.holdId())
                    .orElseThrow(HoldProblems::holdNotFound);
            Instant now = instantAfter(hold.createdAt());
            if (hold.status() == HoldStatus.EXPIRED || (hold.status() == HoldStatus.ACTIVE && hold.isDueAt(now))) {
                throw HoldProblems.holdExpired(hold.id(), hold.expiresAt());
            }
            if (hold.status() != HoldStatus.ACTIVE) {
                throw HoldProblems.holdNotActive(hold.id(), hold.status());
            }
            long captured = request.amount() == null ? hold.amount() : request.amount();
            if (captured < 1 || captured > Money.MAX_AMOUNT) {
                throw LedgerProblems.amountOutOfRange("#/amount");
            }
            if (captured > hold.amount()) {
                throw HoldProblems.captureExceedsHold(captured, hold.amount());
            }
            checkDestinations(request.destinations(), hold, captured);

            // The captured money leaves the held account on the side that lowers its balance: a debit when its
            // balance grows on the credit side (a wallet), a credit when it grows on the debit side (an asset
            // that may not go negative). The destinations take the other side (ADR 33). An account's type never
            // changes, so it is read here without a lock.
            AccountSummary held = directory
                    .find(hold.organizationId(), List.of(hold.accountId()))
                    .get(hold.accountId());
            if (held == null) {
                throw new IllegalStateException(
                        "Hold " + hold.id() + " is on an account its organization does not have");
            }
            Side out = held.type().normalSide() == NormalSide.CREDIT ? Side.DEBIT : Side.CREDIT;
            List<NewLine> lines = new ArrayList<>(request.destinations().size() + 1);
            lines.add(new NewLine(hold.accountId(), out, captured, hold.currency()));
            for (HoldDestination destination : request.destinations()) {
                lines.add(new NewLine(destination.accountId(), out.opposite(), destination.amount(), hold.currency()));
            }
            String description =
                    request.description() == null || request.description().isBlank()
                            ? hold.description()
                            : request.description();
            Entry entry = posting.recordCapture(
                    new NewEntry(
                            hold.organizationId(),
                            EntryKind.HOLD_CAPTURE,
                            description,
                            request.capturedBy(),
                            Origin.hold(hold.id()),
                            lines),
                    new HeldRelease(hold.accountId(), hold.amount()),
                    CAPTURE_LINES,
                    now);
            Hold resolved = holds.markCaptured(hold.id(), captured, entry.id(), now, request.capturedBy());
            events.hold(resolved);
            metrics.holdResolved(HoldStatus.CAPTURED, hold.origin());
            return resolved;
        });
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Hold release(UUID organizationId, UUID holdId, UUID releasedBy) {
        return observed("release", "release hold", () -> {
            if (releasedBy == null) {
                throw new IllegalArgumentException("A hold is released by someone");
            }
            Hold hold = holds.lockForUpdate(organizationId, holdId).orElseThrow(HoldProblems::holdNotFound);
            if (hold.status() == HoldStatus.RELEASED) {
                return hold;
            }
            if (hold.status() != HoldStatus.ACTIVE) {
                throw HoldProblems.holdNotActive(hold.id(), hold.status());
            }
            return released(organizationId, hold, releasedBy);
        });
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean releaseIfActive(UUID organizationId, UUID holdId, UUID releasedBy) {
        if (releasedBy == null) {
            throw new IllegalArgumentException("A hold is released by someone");
        }
        Hold hold = holds.lockForUpdate(organizationId, holdId).orElseThrow(HoldProblems::holdNotFound);
        if (hold.status() != HoldStatus.ACTIVE) {
            return false;
        }
        released(organizationId, hold, releasedBy);
        return true;
    }

    /** Releases an active hold, already locked: its amount is available again. */
    private Hold released(UUID organizationId, Hold hold, UUID releasedBy) {
        Instant now = instantAfter(hold.createdAt());
        balances.lockInPlace(organizationId, List.of(hold.accountId()));
        balances.addInPlace(hold.accountId(), 0, 0, -hold.amount(), now);
        Hold resolved = holds.markReleased(hold.id(), now, releasedBy);
        events.hold(resolved);
        metrics.holdResolved(HoldStatus.RELEASED, hold.origin());
        return resolved;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Hold> find(UUID organizationId, UUID holdId) {
        return holds.find(organizationId, holdId);
    }

    private Hold observed(String operation, String name, Supplier<Hold> action) {
        try {
            return Observation.createNotStarted("ledger.holds." + operation, observations)
                    .contextualName(name)
                    .observe(action);
        } catch (ApiProblem refused) {
            metrics.holdRejected(operation, refused.slug());
            throw refused;
        }
    }

    /** Now, to the millisecond, and never before the hold was placed, whatever the clock did meanwhile. */
    private Instant instantAfter(Instant placedAt) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        return now.isBefore(placedAt) ? placedAt : now;
    }

    /** Rules about the account, read after its balance is locked so that its status cannot change underneath. */
    private static AccountSummary holdable(UUID accountId, AccountSummary account, Set<UUID> locked, String currency) {
        if (account == null) {
            throw LedgerProblems.unknownAccount("#/accountId", accountId);
        }
        if (!account.isPosting()) {
            throw HoldProblems.accountTakesNoHolds(account.id(), account.code(), NotHoldable.GROUP);
        }
        if (!account.isActive()) {
            throw HoldProblems.accountTakesNoHolds(account.id(), account.code(), NotHoldable.CLOSED);
        }
        if (!locked.contains(account.id())) {
            throw HoldProblems.accountTakesNoHolds(account.id(), account.code(), NotHoldable.NO_BALANCE_CONSTRAINT);
        }
        if (!account.currency().equals(currency)) {
            throw LedgerProblems.currencyMismatch("#/currency", account.id(), currency, account.currency());
        }
        return account;
    }

    /** One to 99 destinations, other than the held account and each named once, adding up to the capture. */
    private static void checkDestinations(List<HoldDestination> destinations, Hold hold, long captured) {
        if (destinations.isEmpty() || destinations.size() > MAX_DESTINATIONS) {
            throw CommonProblems.invalidRequest(List.of(new InvalidField(
                    "#/destinations", "Size", "A capture has 1 to " + MAX_DESTINATIONS + " destinations.")));
        }
        Set<UUID> named = new HashSet<>();
        long total = 0;
        for (int index = 0; index < destinations.size(); index++) {
            HoldDestination destination = destinations.get(index);
            String pointer = "#/destinations/" + index;
            if (destination.accountId() == null) {
                throw CommonProblems.invalidRequest(List.of(
                        new InvalidField(pointer + "/accountId", "NotNull", "A destination names its account.")));
            }
            if (destination.accountId().equals(hold.accountId())) {
                throw CommonProblems.invalidRequest(List.of(new InvalidField(
                        pointer + "/accountId",
                        "NotHeldAccount",
                        "Captured money leaves the held account: a destination is another account.")));
            }
            if (!named.add(destination.accountId())) {
                throw CommonProblems.invalidRequest(List.of(
                        new InvalidField(pointer + "/accountId", "Unique", "Each destination account is named once.")));
            }
            if (destination.amount() < 1 || destination.amount() > Money.MAX_AMOUNT) {
                throw LedgerProblems.amountOutOfRange(pointer + "/amount");
            }
            total = Math.addExact(total, destination.amount());
        }
        if (total != captured) {
            throw HoldProblems.captureDestinationsMismatch(captured, total);
        }
    }

    private static String description(String description) {
        String text = description == null ? "" : description.strip();
        if (text.isEmpty() || text.length() > Money.MAX_DESCRIPTION_LENGTH) {
            throw CommonProblems.invalidRequest(List.of(new InvalidField(
                    "#/description",
                    "Size",
                    "A description has 1 to " + Money.MAX_DESCRIPTION_LENGTH + " characters.")));
        }
        return text;
    }
}
