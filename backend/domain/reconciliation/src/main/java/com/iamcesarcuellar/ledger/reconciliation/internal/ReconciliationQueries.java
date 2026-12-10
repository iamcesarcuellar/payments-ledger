package com.iamcesarcuellar.ledger.reconciliation.internal;

import com.iamcesarcuellar.ledger.accounts.AccountDirectory;
import com.iamcesarcuellar.ledger.accounts.AccountSummary;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.reconciliation.ReconciliationProblems;
import com.iamcesarcuellar.ledger.reconciliation.internal.DifferenceRepository.Difference;
import com.iamcesarcuellar.ledger.reconciliation.internal.DifferenceRepository.Filter;
import com.iamcesarcuellar.ledger.reconciliation.internal.DifferenceRepository.HistoryEvent;
import com.iamcesarcuellar.ledger.reconciliation.internal.DifferenceRepository.LineKey;
import com.iamcesarcuellar.ledger.reconciliation.internal.ElementRepository.Attachment;
import com.iamcesarcuellar.ledger.reconciliation.internal.LedgerLineRepository.LedgerLine;
import com.iamcesarcuellar.ledger.reconciliation.internal.ProofService.Proof;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationParticipantRepository.Participant;
import com.iamcesarcuellar.ledger.reconciliation.internal.ResolutionRepository.Resolution;
import com.iamcesarcuellar.ledger.reconciliation.internal.ResolutionService.PlannedEntry;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.FileLine;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.Receipt;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.SettlementFile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the API shows of reconciliation, every read checking {@code reconciliation.view}: the files with their
 * reconciliation, the differences with both sides, the entry they would record and their history, and the proof of
 * balance, read in one snapshot so that all its figures belong to one moment.
 */
@Service
public class ReconciliationQueries {

    /** A page of files and, when more remain, the identifier the next page starts after. */
    public record FilePage(List<SettlementFile> items, UUID nextAfter) {}

    /** One line of a file with the element it belongs to and how that element stands. */
    public record FileLineView(FileLine line, String element, String role, UUID openDifferenceId) {}

    /** A file with its lines, the differences its reconciliation found, and every entry of the mailbox that carried it. */
    public record FileDetail(
            SettlementFile file, List<FileLineView> lines, List<Difference> differences, List<Receipt> receipts) {}

    /** A page of differences. */
    public record DifferencePage(List<Difference> items, UUID nextAfter) {}

    /** The adjusting entry a difference has, with its accounts as they are named now. */
    public record EntryView(AccountSummary debit, AccountSummary credit, long amount) {}

    /**
     * A difference with its two sides (the line of the file and the lines of the ledger that formed it), the entry it
     * would record, the file it was found in, its resolutions and its history.
     */
    public record DifferenceDetail(
            Difference difference,
            FileLine fileLine,
            List<LedgerLine> ledgerLines,
            EntryView entry,
            SettlementFile file,
            List<Resolution> resolutions,
            List<HistoryEvent> history,
            Difference undoes) {}

    private final ReconciliationParticipantRepository participants;
    private final SettlementFileRepository files;
    private final LedgerLineRepository ledgerLines;
    private final ElementRepository elements;
    private final DifferenceRepository differences;
    private final ResolutionRepository resolutions;
    private final ResolutionService resolutionService;
    private final ProofService proofs;
    private final AccountDirectory directory;
    private final ClearingAccounts clearing;

    public ReconciliationQueries(
            ReconciliationParticipantRepository participants,
            SettlementFileRepository files,
            LedgerLineRepository ledgerLines,
            ElementRepository elements,
            DifferenceRepository differences,
            ResolutionRepository resolutions,
            ResolutionService resolutionService,
            ProofService proofs,
            AccountDirectory directory,
            ClearingAccounts clearing) {
        this.participants = participants;
        this.files = files;
        this.ledgerLines = ledgerLines;
        this.elements = elements;
        this.differences = differences;
        this.resolutions = resolutions;
        this.resolutionService = resolutionService;
        this.proofs = proofs;
        this.directory = directory;
        this.clearing = clearing;
    }

    @Transactional(readOnly = true)
    public FilePage files(ActiveOrganization active, String status, UUID after, int limit) {
        active.require(Permission.RECONCILIATION_VIEW);
        List<SettlementFile> rows = files.page(active.organizationId(), status, after, limit + 1);
        if (rows.size() <= limit) {
            return new FilePage(rows, null);
        }
        List<SettlementFile> items = List.copyOf(rows.subList(0, limit));
        return new FilePage(items, items.getLast().id());
    }

    @Transactional(readOnly = true)
    public FileDetail file(ActiveOrganization active, UUID fileId) {
        active.require(Permission.RECONCILIATION_VIEW);
        SettlementFile file =
                files.find(active.organizationId(), fileId).orElseThrow(ReconciliationProblems::fileNotFound);
        Map<Integer, Attachment> attachments = new HashMap<>();
        for (Attachment attachment : elements.attachmentsOf(file.id())) {
            attachments.put(attachment.lineNo(), attachment);
        }
        Map<String, UUID> open = new HashMap<>();
        for (Difference difference :
                differences.page(active.organizationId(), new Filter(null, "open", null), null, 10_000)) {
            open.put(difference.element(), difference.id());
        }
        List<FileLineView> lines = new ArrayList<>();
        for (FileLine line : files.lines(file.id())) {
            Attachment attachment = attachments.get(line.lineNo());
            lines.add(new FileLineView(
                    line,
                    attachment == null ? null : attachment.element(),
                    attachment == null ? null : attachment.role(),
                    attachment == null ? null : open.get(attachment.element())));
        }
        return new FileDetail(
                file,
                lines,
                differences.page(active.organizationId(), new Filter(null, null, file.id()), null, 1_000),
                files.receiptsOf(file.id()));
    }

    /** The file's bytes, exactly as they were taken from the rail, and the file. */
    @Transactional(readOnly = true)
    public Map.Entry<SettlementFile, byte[]> content(ActiveOrganization active, UUID fileId) {
        active.require(Permission.RECONCILIATION_VIEW);
        SettlementFile file =
                files.find(active.organizationId(), fileId).orElseThrow(ReconciliationProblems::fileNotFound);
        return Map.entry(
                file, files.content(active.organizationId(), fileId).orElseThrow(ReconciliationProblems::fileNotFound));
    }

    @Transactional(readOnly = true)
    public DifferencePage differences(ActiveOrganization active, Filter filter, UUID after, int limit) {
        active.require(Permission.RECONCILIATION_VIEW);
        List<Difference> rows = differences.page(active.organizationId(), filter, after, limit + 1);
        if (rows.size() <= limit) {
            return new DifferencePage(rows, null);
        }
        List<Difference> items = List.copyOf(rows.subList(0, limit));
        return new DifferencePage(items, items.getLast().id());
    }

    @Transactional(readOnly = true)
    public DifferenceDetail difference(ActiveOrganization active, UUID differenceId) {
        active.require(Permission.RECONCILIATION_VIEW);
        Difference difference = differences
                .find(active.organizationId(), differenceId)
                .orElseThrow(ReconciliationProblems::differenceNotFound);
        FileLine fileLine = difference.lineFileId() == null
                ? null
                : files.line(difference.lineFileId(), difference.lineNo()).orElse(null);
        List<LineKey> keys = differences.ledgerLineKeys(difference.id());
        List<LedgerLine> lines = ledgerLines.byKeys(
                keys.stream().map(LineKey::entryId).toList(),
                keys.stream().map(LineKey::lineNo).toList());
        PlannedEntry planned = resolutionService.plan(active.organizationId(), difference);
        Map<UUID, AccountSummary> named =
                directory.find(active.organizationId(), List.of(planned.debitAccount(), planned.creditAccount()));
        EntryView entry =
                new EntryView(named.get(planned.debitAccount()), named.get(planned.creditAccount()), planned.amount());
        Optional<Difference> undoes = difference.undoesId() == null
                ? Optional.empty()
                : differences.find(active.organizationId(), difference.undoesId());
        return new DifferenceDetail(
                difference,
                fileLine,
                lines,
                entry,
                files.find(active.organizationId(), difference.fileId()).orElse(null),
                resolutions.of(difference.id()),
                differences.history(difference.id()),
                undoes.orElse(null));
    }

    @Transactional(readOnly = true)
    public Resolution resolution(ActiveOrganization active, UUID resolutionId) {
        active.require(Permission.RECONCILIATION_VIEW);
        return resolutions
                .find(active.organizationId(), resolutionId)
                .orElseThrow(ReconciliationProblems::resolutionNotFound);
    }

    /**
     * The organization's proof of balance now, every figure read in one snapshot; before the ledger first reads its
     * mailbox, with its clearing account's balance all in transit. Empty only for a chart with no clearing account.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<Proof> proof(ActiveOrganization active) {
        active.require(Permission.RECONCILIATION_VIEW);
        UUID organizationId = active.organizationId();
        return participants
                .find(organizationId)
                .map(proofs::current)
                .or(() -> clearing.clearing(organizationId)
                        .map(account -> proofs.beforeAnyFile(organizationId, account)));
    }

    /** The proof of every organization, for the gauges: what nothing explains, read each in its own snapshot. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Proof proofOf(Participant participant) {
        return proofs.current(participant);
    }
}
