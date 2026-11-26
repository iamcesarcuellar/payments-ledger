package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.accounts.AccountDirectory;
import com.iamcesarcuellar.ledger.accounts.AccountSummary;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.ledger.Entry;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Ledger;
import com.iamcesarcuellar.ledger.ledger.LedgerProblems;
import com.iamcesarcuellar.ledger.ledger.Line;
import com.iamcesarcuellar.ledger.ledger.NewEntry;
import com.iamcesarcuellar.ledger.ledger.NewLine;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Journal entries of the active organization, as the API offers them: manual entries and reversals
 * go through the same {@link Ledger} entry point as every other module.
 */
@Service
public class EntryService {

    private final Ledger ledger;
    private final EntryRepository entries;
    private final AccountDirectory directory;

    public EntryService(Ledger ledger, EntryRepository entries, AccountDirectory directory) {
        this.ledger = ledger;
        this.entries = entries;
        this.directory = directory;
    }

    /** An entry with the accounts its lines name, as they are now. */
    public record EntryDetail(Entry entry, Map<UUID, AccountSummary> accounts) {
    }

    /** A page of entries and, when more remain, the identifier the next page starts after. */
    public record EntryPage(List<EntrySummary> items, UUID nextAfter) {
    }

    @Transactional
    public EntryDetail recordManual(ActiveOrganization active, String description, List<NewLine> lines) {
        active.require(Permission.ENTRIES_RECORD);
        return detail(active, ledger.record(new NewEntry(active.organizationId(), EntryKind.MANUAL, description,
                active.userId(), null, lines)));
    }

    @Transactional
    public EntryDetail reverse(ActiveOrganization active, UUID entryId, String description) {
        active.require(Permission.ENTRIES_RECORD);
        return detail(active, ledger.reverse(active.organizationId(), entryId, active.userId(), description));
    }

    @Transactional(readOnly = true)
    public EntryDetail get(ActiveOrganization active, UUID entryId) {
        active.require(Permission.ENTRIES_VIEW);
        return detail(active, entries.find(active.organizationId(), entryId).orElseThrow(LedgerProblems::entryNotFound));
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

    private EntryDetail detail(ActiveOrganization active, Entry entry) {
        return new EntryDetail(entry, directory.find(active.organizationId(),
                entry.lines().stream().map(Line::accountId).distinct().toList()));
    }
}
