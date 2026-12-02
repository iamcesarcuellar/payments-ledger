package com.iamcesarcuellar.ledger.reconciliation.web;

import com.iamcesarcuellar.ledger.accounts.AccountSummary;
import com.iamcesarcuellar.ledger.common.ids.ActorKind;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.reconciliation.internal.DifferenceRepository.Difference;
import com.iamcesarcuellar.ledger.reconciliation.internal.DifferenceRepository.HistoryEvent;
import com.iamcesarcuellar.ledger.reconciliation.internal.LedgerLineRepository.LedgerLine;
import com.iamcesarcuellar.ledger.reconciliation.internal.MailboxService.Poll;
import com.iamcesarcuellar.ledger.reconciliation.internal.ProofService.Proof;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationQueries.DifferenceDetail;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationQueries.FileDetail;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationQueries.FileLineView;
import com.iamcesarcuellar.ledger.reconciliation.internal.ResolutionRepository.Resolution;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.FileLine;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.Receipt;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.SettlementFile;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Response bodies of the reconciliation endpoints. Amounts are integers of COP's minor unit; signed ones say so. */
public final class ReconciliationResponses {

    private ReconciliationResponses() {}

    /**
     * What a file's reconciliation left on it: the clearing account's balance in the ledger, what was in transit, what
     * the open differences added up to and what nothing explained (always zero) at that moment, how many of its lines
     * matched, and the differences opened, by type.
     */
    public record PhotoResponse(
            long ledgerBalance,
            long inTransit,
            long openAmount,
            long unexplained,
            int matchedLines,
            Map<String, Integer> differencesOpened) {}

    /**
     * A settlement file: its number, date and period (from the cut before to its own cut), its balances and totals as it
     * states them, its SHA-256, where it stands (its {@code status}: waiting_previous, validated, rejected with its
     * reason, or reconciled) and, once reconciled, its photo.
     */
    public record FileResponse(
            UUID id,
            String messageId,
            Integer sequence,
            LocalDate settlementDate,
            Instant periodFrom,
            Instant periodTo,
            String currency,
            Long openingBalance,
            Long closingBalance,
            Integer lineCount,
            Integer creditCount,
            Long creditSum,
            Integer debitCount,
            Long debitSum,
            String sha256,
            int size,
            Instant receivedAt,
            String status,
            String rejectionReason,
            Instant validatedAt,
            Instant reconciledAt,
            PhotoResponse photo) {

        /** The differences of a reconciled file, counted by type, as the file keeps them. */
        private static final TypeReference<Map<String, Integer>> DIFFERENCES_BY_TYPE = new TypeReference<>() {};

        static FileResponse of(SettlementFile file, JsonMapper json) {
            PhotoResponse photo = file.reconciledAt() == null
                    ? null
                    : new PhotoResponse(
                            file.ledgerBalance(),
                            file.inTransit(),
                            file.openAmount(),
                            file.unexplained(),
                            file.matchedLines(),
                            file.differences() == null
                                    ? Map.of()
                                    : json.readValue(file.differences(), DIFFERENCES_BY_TYPE));
            return new FileResponse(
                    file.id(),
                    file.messageId(),
                    file.sequence(),
                    file.settlementDate(),
                    file.periodFrom(),
                    file.periodTo(),
                    file.currency(),
                    file.openingBalance(),
                    file.closingBalance(),
                    file.lineCount(),
                    file.creditCount(),
                    file.creditSum(),
                    file.debitCount(),
                    file.debitSum(),
                    HexFormat.of().formatHex(file.sha256()),
                    file.size(),
                    file.receivedAt(),
                    file.status(),
                    file.rejectionReason(),
                    file.validatedAt(),
                    file.reconciledAt(),
                    photo);
        }
    }

    public record FilePageResponse(List<FileResponse> items, String nextCursor) {}

    /**
     * A line of a file: a transfer received (credit, referenced by the rail's transaction identifier) or a return sent
     * (debit, referenced by the identifier the organization gave it), with what reconciliation made of it once reconciled:
     * {@code role} primary (the first line of its operation) or duplicate, and the open difference of its element, if any.
     */
    public record FileLineResponse(
            int lineNo,
            String direction,
            String kind,
            long amount,
            String reference,
            String endToEndId,
            String originalTransactionId,
            LocalDate settlementDate,
            Instant bookedAt,
            String role,
            UUID openDifferenceId) {

        static FileLineResponse of(FileLine line, String role, UUID openDifferenceId) {
            return new FileLineResponse(
                    line.lineNo(),
                    line.direction(),
                    line.kind(),
                    line.amount(),
                    line.reference(),
                    line.endToEndId(),
                    line.originalTransactionId(),
                    line.settlementDate(),
                    line.bookedAt(),
                    role,
                    openDifferenceId);
        }

        static FileLineResponse of(FileLineView view) {
            return of(view.line(), view.role(), view.openDifferenceId());
        }
    }

    /** An entry of the rail's mailbox that carried the file: stored, or repeated (the same message, no effect). */
    public record ReceiptResponse(long mailboxSequence, String outcome, String detail, Instant receivedAt) {

        static ReceiptResponse of(Receipt receipt) {
            return new ReceiptResponse(
                    receipt.mailboxSequence(), receipt.outcome(), receipt.detail(), receipt.receivedAt());
        }
    }

    public record FileDetailResponse(
            FileResponse file,
            List<FileLineResponse> lines,
            List<DifferenceResponse> differences,
            List<ReceiptResponse> receipts) {

        static FileDetailResponse of(FileDetail detail, JsonMapper json) {
            return new FileDetailResponse(
                    FileResponse.of(detail.file(), json),
                    detail.lines().stream().map(FileLineResponse::of).toList(),
                    detail.differences().stream().map(DifferenceResponse::of).toList(),
                    detail.receipts().stream().map(ReceiptResponse::of).toList());
        }
    }

    /**
     * A difference: its type, its amount (what the file says minus what the ledger says of that operation, as an effect on
     * the organization's position at the rail: positive when the rail says there is more), the rail's reference of the
     * operation (none for a ledger line without one), the file it was found in, and where it stands: open, or closed
     * {@code adjusted}, {@code late} (with how long the missing part took, in milliseconds) or {@code reversed}. A late
     * difference says what arrived ({@code cause}: rail, ledger or reversal) and which adjusted difference it undoes.
     */
    public record DifferenceResponse(
            UUID id,
            String type,
            long amount,
            String currency,
            String reference,
            UUID fileId,
            String status,
            String closedHow,
            Long lateByMs,
            String cause,
            UUID undoesDifferenceId,
            Instant dueAt,
            Instant openedAt,
            Instant closedAt) {

        static DifferenceResponse of(Difference difference) {
            return new DifferenceResponse(
                    difference.id(),
                    difference.type(),
                    difference.amount(),
                    "COP",
                    difference.reference(),
                    difference.fileId(),
                    difference.status(),
                    difference.closedHow(),
                    difference.lateByMs(),
                    difference.cause(),
                    difference.undoesId(),
                    difference.dueAt(),
                    difference.openedAt(),
                    difference.closedAt());
        }
    }

    public record DifferencePageResponse(List<DifferenceResponse> items, String nextCursor) {}

    /** A line of the rail clearing account that formed a difference. */
    public record LedgerLineResponse(
            UUID entryId,
            int lineNo,
            String side,
            long amount,
            Instant recordedAt,
            String entryKind,
            String reference) {

        static LedgerLineResponse of(LedgerLine line) {
            return new LedgerLineResponse(
                    line.entryId(),
                    line.lineNo(),
                    line.side(),
                    line.amount(),
                    line.recordedAt(),
                    line.entryKind(),
                    line.reference());
        }
    }

    /** An account of the adjusting entry, as it is named now. */
    public record AccountRef(UUID id, String code, String name) {

        static AccountRef of(AccountSummary account) {
            return account == null ? null : new AccountRef(account.id(), account.code(), account.name());
        }
    }

    /** The adjusting entry a difference has: its two lines, fixed by the difference. */
    public record PlannedEntryResponse(AccountRef debit, AccountRef credit, long amount, String currency) {}

    /**
     * A proposed adjustment and its decision: {@code pending}, {@code approved} (with its entry), {@code rejected},
     * {@code withdrawn} by whoever proposed it, or {@code cancelled} by the system when its difference closed on its own
     * ({@code cancelReason} late or reversed).
     */
    public record ResolutionResponse(
            UUID id,
            UUID differenceId,
            String status,
            long amount,
            long effect,
            UUID debitAccountId,
            UUID creditAccountId,
            UUID proposedBy,
            ActorKind proposedByKind,
            Instant proposedAt,
            String proposalNote,
            UUID decidedBy,
            ActorKind decidedByKind,
            Instant decidedAt,
            String decisionNote,
            String cancelReason,
            UUID entryId) {

        static ResolutionResponse of(Resolution resolution) {
            return new ResolutionResponse(
                    resolution.id(),
                    resolution.differenceId(),
                    resolution.status(),
                    resolution.amount(),
                    resolution.effect(),
                    resolution.debitAccount(),
                    resolution.creditAccount(),
                    resolution.proposedBy(),
                    Actors.kindOf(resolution.proposedBy()),
                    resolution.proposedAt(),
                    resolution.proposalNote(),
                    resolution.decidedBy(),
                    Actors.kindOf(resolution.decidedBy()),
                    resolution.decidedAt(),
                    resolution.decisionNote(),
                    resolution.cancelReason(),
                    resolution.entryId());
        }
    }

    /** A change in a difference's history: opened, proposed, approved, rejected, withdrawn, cancelled or closed. */
    public record HistoryResponse(
            String what, UUID actor, ActorKind actorKind, UUID adjustmentId, String detail, Instant at) {

        static HistoryResponse of(HistoryEvent event) {
            return new HistoryResponse(
                    event.what(),
                    event.actor(),
                    Actors.kindOf(event.actor()),
                    event.resolutionId(),
                    event.detail(),
                    event.at());
        }
    }

    public record DifferenceDetailResponse(
            DifferenceResponse difference,
            FileLineResponse fileLine,
            List<LedgerLineResponse> ledgerLines,
            PlannedEntryResponse entry,
            FileResponse file,
            List<ResolutionResponse> adjustments,
            List<HistoryResponse> history,
            DifferenceResponse undoes) {

        static DifferenceDetailResponse of(DifferenceDetail detail, JsonMapper json) {
            return new DifferenceDetailResponse(
                    DifferenceResponse.of(detail.difference()),
                    detail.fileLine() == null ? null : FileLineResponse.of(detail.fileLine(), null, null),
                    detail.ledgerLines().stream().map(LedgerLineResponse::of).toList(),
                    new PlannedEntryResponse(
                            AccountRef.of(detail.entry().debit()),
                            AccountRef.of(detail.entry().credit()),
                            detail.entry().amount(),
                            "COP"),
                    detail.file() == null ? null : FileResponse.of(detail.file(), json),
                    detail.resolutions().stream().map(ResolutionResponse::of).toList(),
                    detail.history().stream().map(HistoryResponse::of).toList(),
                    detail.undoes() == null ? null : DifferenceResponse.of(detail.undoes()));
        }
    }

    /** The last reconciled file the proof stands on. */
    public record ProofFileResponse(UUID id, int sequence, LocalDate settlementDate, Instant cut) {}

    /**
     * The proof of balance: the clearing account's balance in the ledger ({@code ledgerBalance}) against the last reconciled
     * file's closing balance, plus what is in transit, minus what the open differences add up to. {@code unexplained} is
     * what the equality leaves over: always zero, and anything else is a defect. {@code reconciled} is false while no file
     * has been reconciled yet: everything is then in transit.
     */
    public record ProofResponse(
            boolean reconciled,
            ProofFileResponse file,
            long ledgerBalance,
            long closingBalance,
            long inTransit,
            long openDifferences,
            long openAmount,
            long unexplained,
            boolean holds,
            String currency,
            Instant checkedAt) {

        static ProofResponse of(Proof proof) {
            ProofFileResponse file = proof.file() == null
                    ? null
                    : new ProofFileResponse(
                            proof.file().id(),
                            proof.file().sequence(),
                            proof.file().settlementDate(),
                            proof.file().periodTo());
            return new ProofResponse(
                    proof.hasFile(),
                    file,
                    proof.ledgerBalance(),
                    proof.closingBalance(),
                    proof.inTransit(),
                    proof.openCount(),
                    proof.openAmount(),
                    proof.unexplained(),
                    proof.unexplained() == 0,
                    "COP",
                    proof.checkedAt());
        }
    }

    /** What reading the mailbox now did: entries read, files kept, repetitions, conflicts and files rejected. */
    public record PollResponse(
            boolean answered, int entries, int stored, int repeated, int conflicts, int rejected, long lastSequence) {

        static PollResponse of(Poll poll) {
            return new PollResponse(
                    poll.answered(),
                    poll.entries(),
                    poll.stored(),
                    poll.repeated(),
                    poll.conflicts(),
                    poll.rejected(),
                    poll.lastSequence());
        }
    }
}
