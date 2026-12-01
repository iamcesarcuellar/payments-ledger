package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.accounts.AccountDirectory;
import com.iamcesarcuellar.ledger.accounts.AccountSummary;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.ledger.Entry;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Hold;
import com.iamcesarcuellar.ledger.ledger.Ledger;
import com.iamcesarcuellar.ledger.ledger.LedgerProblems;
import com.iamcesarcuellar.ledger.ledger.Line;
import com.iamcesarcuellar.ledger.ledger.NewEntry;
import com.iamcesarcuellar.ledger.ledger.NewLine;
import com.iamcesarcuellar.ledger.ledger.Origin;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Journal entries of the active organization, as the API offers them: manual entries and reversals
 * go through the same {@link Ledger} entry point as every other module. An entry that an operation recorded (a
 * payment's, a return's, or the capture of a hold that comes from an operation) is undone only by its own module,
 * never reversed by hand (ADR 57).
 */
@Service
public class EntryService {

    private final Ledger ledger;
    private final EntryRepository entries;
    private final HoldRepository holds;
    private final AccountDirectory directory;

    public EntryService(Ledger ledger, EntryRepository entries, HoldRepository holds, AccountDirectory directory) {
        this.ledger = ledger;
        this.entries = entries;
        this.holds = holds;
        this.directory = directory;
    }

    /**
     * An entry with the accounts its lines name, as they are now, whether the API reverses it by hand (not a reversal, not
     * reversed yet, and not recorded by an operation), and the seal that holds it (null while it waits for one).
     */
    public record EntryDetail(Entry entry, Map<UUID, AccountSummary> accounts, boolean reversible, Long sealNumber) {}

    /** The entries of one or several operations, in the order they were recorded, and every account they touch. */
    public record Trail(List<EntryDetail> entries, Map<UUID, AccountSummary> accounts) {}

    /** At most this many operations in one trail. */
    public static final int TRAIL_ORIGINS = 20;

    /** A page of entries and, when more remain, the identifier the next page starts after. */
    public record EntryPage(List<EntrySummary> items, UUID nextAfter) {}

    @Transactional
    public EntryDetail recordManual(ActiveOrganization active, String description, List<NewLine> lines) {
        active.require(Permission.ENTRIES_RECORD);
        return detail(
                active,
                ledger.record(new NewEntry(
                        active.organizationId(), EntryKind.MANUAL, description, active.actorId(), null, lines)));
    }

    /** Reverses a manual entry, or the capture of a hold placed by hand; an operation's entries are refused. */
    @Transactional
    public EntryDetail reverse(ActiveOrganization active, UUID entryId, String description) {
        active.require(Permission.ENTRIES_RECORD);
        Entry original = entries.find(active.organizationId(), entryId).orElseThrow(LedgerProblems::entryNotFound);
        Origin operation = operation(active.organizationId(), original);
        if (operation != null) {
            throw LedgerProblems.entryFromOperation(original.id(), operation);
        }
        return detail(active, ledger.reverse(active.organizationId(), entryId, active.actorId(), description));
    }

    @Transactional(readOnly = true)
    public EntryDetail get(ActiveOrganization active, UUID entryId) {
        active.require(Permission.ENTRIES_VIEW);
        return detail(
                active, entries.find(active.organizationId(), entryId).orElseThrow(LedgerProblems::entryNotFound));
    }

    /**
     * The trail of an operation (ADR 118): the entries whose origin is any of these, in the order they were recorded, read
     * in one snapshot. A payment's trail names the payment, its return and the holds of its return and refunds.
     */
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Trail trail(ActiveOrganization active, List<Origin> origins) {
        active.require(Permission.ENTRIES_VIEW);
        Map<UUID, Long> seals = new java.util.HashMap<>();
        List<Entry> found = entries.byOrigins(active.organizationId(), origins, seals);
        Map<UUID, AccountSummary> accounts = directory.find(
                active.organizationId(),
                found.stream()
                        .flatMap(entry -> entry.lines().stream())
                        .map(Line::accountId)
                        .distinct()
                        .toList());
        List<EntryDetail> details = found.stream()
                .map(entry -> new EntryDetail(
                        entry,
                        accounts,
                        entry.kind() != EntryKind.REVERSAL
                                && entry.reversedBy() == null
                                && operation(active.organizationId(), entry) == null,
                        seals.get(entry.id())))
                .toList();
        return new Trail(details, accounts);
    }

    @Transactional(readOnly = true)
    public EntryPage list(ActiveOrganization active, EntryFilter filter, UUID after, int limit) {
        active.require(Permission.ENTRIES_VIEW);
        List<EntrySummary> rows = entries.page(active.organizationId(), filter, after, limit + 1);
        if (rows.size() <= limit) {
            return new EntryPage(rows, null);
        }
        List<EntrySummary> items = List.copyOf(rows.subList(0, limit));
        return new EntryPage(items, items.getLast().id());
    }

    /**
     * The operation that recorded the entry, if any: a payment for its entry, a return for its entries, a payout for
     * the entry of each of its steps, and for the capture of a hold, the operation that hold comes from (a return's or a
     * refund's). Kinds and origins never change, so nothing is locked.
     */
    private Origin operation(UUID organizationId, Entry entry) {
        if (entry.kind().isFromOperation()) {
            return entry.origin();
        }
        return switch (entry.kind()) {
            case HOLD_CAPTURE ->
                holds.find(organizationId, entry.origin().id())
                        .map(Hold::origin)
                        .orElse(null);
            default -> null;
        };
    }

    private EntryDetail detail(ActiveOrganization active, Entry entry) {
        boolean reversible = entry.kind() != EntryKind.REVERSAL
                && entry.reversedBy() == null
                && operation(active.organizationId(), entry) == null;
        return new EntryDetail(
                entry,
                directory.find(
                        active.organizationId(),
                        entry.lines().stream().map(Line::accountId).distinct().toList()),
                reversible,
                entries.sealOf(entry.id()));
    }
}
