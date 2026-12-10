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
import io.swagger.v3.oas.annotations.media.Schema;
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
            @Schema(
                    description = "The balance of the rail clearing account (1100) in the ledger when the file was"
                            + " reconciled, debits minus credits, in the minor unit of its currency.")
            long ledgerBalance,

            @Schema(
                    description = "What was in transit when the file was reconciled: what the ledger had recorded in"
                            + " 1100 from the file's cut on and reconciliation had not matched or put in a difference yet,"
                            + " adjustments apart, in the minor unit of its currency.")
            long inTransit,

            @Schema(
                    description = "What the organization's open differences added up to when the file was"
                            + " reconciled, each with its sign, in the minor unit of its currency.")
            long openAmount,

            @Schema(
                    description = "What the proof of balance left over when the file was reconciled, in the minor"
                            + " unit of its currency: zero when the equality held.")
            long unexplained,

            @Schema(
                    description = "How many of the file's lines matched the ledger when it was reconciled: lines"
                            + " that were the first of their operation in any file, whose operation had lines in the ledger"
                            + " and no open difference.")
            int matchedLines,

            @Schema(
                    description =
                            "How many differences the file's reconciliation opened, keyed by type (such as"
                                    + " `missing_in_ledger`); a type with none is left out, and the map is empty when none opened.")
            Map<String, Integer> differencesOpened) {}

    /**
     * A settlement file: its number, date and period (from the cut before to its own cut), its balances as it states
     * them, its totals as counted from its lines (only compared with those it states), its SHA-256, where it stands (its
     * {@code status}: waiting_previous, validated, rejected with its
     * reason, or reconciled) and, once reconciled, its photo.
     */
    public record FileResponse(
            @Schema(description = "The settlement file's identifier.")
            UUID id,

            @Schema(
                    description = "The message identifier the file carries; for a file that could not be read, the"
                            + " one its mailbox entry gave.")
            String messageId,

            @Schema(
                    description = "The file's number, as it states it; the first file is 1. Null when the file could"
                            + " not be read.")
            Integer sequence,

            @Schema(
                    description = "The settlement date of the simulated instant-payment rail the file closes, the"
                            + " date of its closing balance; null when the file could not be read.")
            LocalDate settlementDate,

            @Schema(
                    description = "The start of the file's period, as it states it; null when the file could not be"
                            + " read.")
            Instant periodFrom,

            @Schema(
                    description = "The end of the file's period, its cut: the ledger compares the file with"
                            + " the lines of 1100 recorded before it. Null when the file could not be read.")
            Instant periodTo,

            @Schema(
                    description = "The currency, by its ISO 4217 code, as the file states it: COP unless the file"
                            + " was rejected; null when it could not be read.")
            String currency,

            @Schema(
                    description = "The opening balance the file states, in the minor unit of its currency, negative"
                            + " for a debit balance; null when the file could not be read.")
            Long openingBalance,

            @Schema(
                    description = "The closing balance the file states, in the minor unit of its currency, negative"
                            + " for a debit balance; null when the file could not be read.")
            Long closingBalance,

            @Schema(
                    description = "How many lines the file has, counted, not taken from the totals it states; null"
                            + " when the file could not be read.")
            Integer lineCount,

            @Schema(
                    description = "How many of its lines are credits, counted from its lines; null when the file"
                            + " could not be read.")
            Integer creditCount,

            @Schema(
                    description = "What its credit lines add up to, in the minor unit of its currency, counted from"
                            + " its lines; null when the file could not be read.")
            Long creditSum,

            @Schema(
                    description = "How many of its lines are debits, counted from its lines; null when the file"
                            + " could not be read.")
            Integer debitCount,

            @Schema(
                    description = "What its debit lines add up to, in the minor unit of its currency, counted from"
                            + " its lines; null when the file could not be read.")
            Long debitSum,

            @Schema(
                    description = "The SHA-256 of the file's bytes, in lowercase hexadecimal: the digest of what the"
                            + " content download answers.")
            String sha256,

            @Schema(description = "How many bytes the file has.")
            int size,

            @Schema(description = "When the ledger took the file from the mailbox.")
            Instant receivedAt,

            @Schema(
                    description = "Where the file stands. `waiting_previous`: it waits for a file with the number"
                            + " before it that is not rejected and does not wait; `validated`: it passed its checks, opening"
                            + " where that file closed, or at zero for the first, and waits to be reconciled; `rejected`: it"
                            + " could not be read or failed a check, as `rejectionReason` says, is never applied and leaves"
                            + " its number to another file; `reconciled`: compared with the ledger, as `photo` shows.",
                    allowableValues = {"waiting_previous", "validated", "rejected", "reconciled"})
            String status,

            @Schema(description = "Why the file was rejected, in English; null unless it is rejected.")
            String rejectionReason,

            @Schema(
                    description = "When the file was validated; null while it waits for the file before it, and"
                            + " for a rejected file.")
            Instant validatedAt,

            @Schema(description = "When the file was reconciled; null until then.")
            Instant reconciledAt,

            @Schema(description = "What the file's reconciliation left on it; null until the file is reconciled.")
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

    public record FilePageResponse(
            @Schema(description = "The page's settlement files, newest first.")
            List<FileResponse> items,

            @Schema(description = "The cursor of the next page, passed back as `cursor`; null on the last page.")
            String nextCursor) {}

    /**
     * A line of a file: a transfer received (credit, referenced by the rail's transaction identifier) or a return sent
     * (debit, referenced by the identifier the organization gave it), with what reconciliation made of it once reconciled:
     * {@code role} primary (the first line of its operation) or duplicate, and the open difference of its element, if any.
     */
    public record FileLineResponse(
            @Schema(description = "The line's number in the file, from 1, in the file's order.")
            int lineNo,

            @Schema(
                    description = "Which way the line moves the organization's position at the simulated rail."
                            + " `credit`: it adds to it; `debit`: it takes from it.",
                    allowableValues = {"credit", "debit"})
            String direction,

            @Schema(
                    description = "What the line is. `transfer`: a transfer the simulated rail settled; `return`: a"
                            + " return the organization sent, whole or a refund.",
                    allowableValues = {"transfer", "return"})
            String kind,

            @Schema(
                    description = "The line's amount, in the minor unit of its currency; `direction` says which way"
                            + " it goes.")
            long amount,

            @Schema(
                    description = "What both sides know the operation by: the rail's transaction identifier of a"
                            + " transfer, or the identifier the organization gave a return.")
            String reference,

            @Schema(
                    description = "A transfer's end-to-end identifier, as the file carries it; null for a return,"
                            + " and when the file carries none.")
            String endToEndId,

            @Schema(
                    description = "The rail's transaction identifier of the transfer a return gives back; null"
                            + " for a transfer, and when the file carries none.")
            String originalTransactionId,

            @Schema(description = "The settlement date of the simulated rail the line settled on.")
            LocalDate settlementDate,

            @Schema(description = "When the simulated rail booked the line, as the file states it.")
            Instant bookedAt,

            @Schema(
                    description = "What reconciliation made of the line; null until the file is reconciled, and"
                            + " always null in a difference's `fileLine`. `primary`: the first line of the reconciled files"
                            + " with its reference and direction; `duplicate`: a later one.",
                    allowableValues = {"primary", "duplicate"})
            String role,

            @Schema(
                    description =
                            "The open difference the line belongs to, if any, among the organization's newest"
                                    + " 10,000 open differences: its operation's for a `primary` line, its own for a `duplicate`"
                                    + " one. Null otherwise, until the file is reconciled, and always in a difference's `fileLine`.")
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
    public record ReceiptResponse(
            @Schema(description = "The entry's number in the organization's mailbox at the simulated rail.")
            long mailboxSequence,

            @Schema(
                    description =
                            "What the entry was. `stored`: it brought the file, kept then for the first time,"
                                    + " rejected or not; `repeated`: the same message with the same content again, with no effect.",
                    allowableValues = {"stored", "repeated"})
            String outcome,

            @Schema(
                    description = "What the entry did, in English: null for `stored`; for `repeated`, that it had no"
                            + " effect.")
            String detail,

            @Schema(description = "When the ledger took the entry from the mailbox.")
            Instant receivedAt) {

        static ReceiptResponse of(Receipt receipt) {
            return new ReceiptResponse(
                    receipt.mailboxSequence(), receipt.outcome(), receipt.detail(), receipt.receivedAt());
        }
    }

    public record FileDetailResponse(
            @Schema(description = "The settlement file.") FileResponse file,

            @Schema(description = "The file's lines, in the file's order, each with what reconciliation made of it.")
            List<FileLineResponse> lines,

            @Schema(description = "The differences found with the file, newest first: the newest 1,000 at most.")
            List<DifferenceResponse> differences,

            @Schema(description = "The entries of the rail's mailbox that carried the file, in the mailbox's order.")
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
            @Schema(description = "The difference's identifier.")
            UUID id,

            @Schema(
                    description = "The difference's type. `missing_in_ledger`: a line of a file that no line of the"
                            + " ledger answers; `missing_in_rail`: a line of the ledger, recorded before a file's cut, that"
                            + " no file carries and no reversal explains; `amount_mismatch`: the same reference and"
                            + " direction on both sides, with another amount; `duplicate`: a line of a file whose reference"
                            + " and direction an earlier line of a reconciled file carries; `late`: what was missing arrived"
                            + " after its adjustment was approved, and its entry undoes that adjustment.",
                    allowableValues = {"missing_in_ledger", "missing_in_rail", "amount_mismatch", "duplicate", "late"})
            String type,

            @Schema(
                    description =
                            "What the difference lacks, in the minor unit of its currency, as an effect on the"
                                    + " organization's position at the rail: what the file says minus what the ledger says, minus"
                                    + " what approved adjustments added. Positive when the rail says there is more; never zero.")
            long amount,

            @Schema(description = "The currency, by its ISO 4217 code: always COP.")
            String currency,

            @Schema(
                    description = "The rail's reference of the operation: a transfer's transaction identifier at the"
                            + " simulated rail, or the identifier the organization gave a return; null for a line of the"
                            + " ledger without one.")
            String reference,

            @Schema(
                    description = "The settlement file the difference was found with: the file being reconciled, or"
                            + " the last one reconciled when what formed it arrived after that file's cut.")
            UUID fileId,

            @Schema(
                    description = "Where the difference stands. `open`: waiting to be resolved; `closed`:"
                            + " resolved, as `closedHow` says.",
                    allowableValues = {"open", "closed"})
            String status,

            @Schema(
                    description = "How the difference closed; null while it is open. `adjusted`: an approved"
                            + " adjustment recorded its entry; `late`: something it lacked arrived later, in a file or"
                            + " in the ledger, and it closed on its own, the rest, if any, in a new difference; `reversed`:"
                            + " the reversal of its line of the ledger arrived, and it closed on its own.",
                    allowableValues = {"adjusted", "late", "reversed"})
            String closedHow,

            @Schema(
                    description = "How long what arrived took, in milliseconds from `dueAt`; null unless the"
                            + " difference closed `late` or `reversed`.")
            Long lateByMs,

            @Schema(
                    description = "What arrived to open a `late` difference; null for every other type. `rail`: a"
                            + " line of a file; `ledger`: a line the ledger recorded; `reversal`: a reversal"
                            + " the ledger recorded.",
                    allowableValues = {"rail", "ledger", "reversal"})
            String cause,

            @Schema(
                    description = "The difference whose approved adjustment a `late` difference's entry undoes; null"
                            + " for every other type.")
            UUID undoesDifferenceId,

            @Schema(
                    description = "When what the difference lacks was due: the cut of a file, or when the ledger"
                            + " recorded the line that brought it after a cut. `lateByMs` counts from it.")
            Instant dueAt,

            @Schema(description = "When the difference opened.")
            Instant openedAt,

            @Schema(description = "When the difference closed; null while it is open.")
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

    public record DifferencePageResponse(
            @Schema(description = "The page's differences, newest first.")
            List<DifferenceResponse> items,

            @Schema(description = "The cursor of the next page, passed back as `cursor`; null on the last page.")
            String nextCursor) {}

    /** A line of the rail clearing account that formed a difference. */
    public record LedgerLineResponse(
            @Schema(description = "The identifier of the journal entry the line belongs to.")
            UUID entryId,

            @Schema(description = "The line's number in its entry.")
            int lineNo,

            @Schema(
                    description = "The line's side in the rail clearing account. `debit`: it adds to the account;"
                            + " `credit`: it takes from it.",
                    allowableValues = {"debit", "credit"})
            String side,

            @Schema(
                    description =
                            "The line's amount, in the minor unit of its currency; `side` says which way it" + " goes.")
            long amount,

            @Schema(description = "When the ledger recorded the line's entry.")
            Instant recordedAt,

            @Schema(
                    description = "The kind of the line's entry, such as `incoming_payment`, `hold_capture`,"
                            + " `payment_return`, `manual` or `reversal`; never `reconciliation_adjustment`, whose lines"
                            + " belong to their difference.")
            String entryKind,

            @Schema(
                    description =
                            "The rail's reference of the operation the line's entry comes from: of an incoming"
                                    + " payment, the rail's transaction identifier; of a return or a refund, the identifier the"
                                    + " organization gave it. Null when the entry comes from none, as a manual entry or a reversal.")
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
    public record AccountRef(
            @Schema(description = "The account's identifier.")
            UUID id,

            @Schema(description = "The account's code in the chart of accounts.")
            String code,

            @Schema(description = "The account's name, as it is now.")
            String name) {

        static AccountRef of(AccountSummary account) {
            return account == null ? null : new AccountRef(account.id(), account.code(), account.name());
        }
    }

    /** The adjusting entry a difference has: its two lines, fixed by the difference. */
    public record PlannedEntryResponse(
            @Schema(
                    description = "The account the entry debits: 1100 for a positive difference, 5300 for a negative"
                            + " one, and for a late difference the account the undone adjustment credited.")
            AccountRef debit,

            @Schema(
                    description = "The account the entry credits: 2800 for a positive difference, 1100 for a negative"
                            + " one, and for a late difference the account the undone adjustment debited.")
            AccountRef credit,

            @Schema(
                    description = "The entry's amount, the difference's amount without its sign, in the minor unit"
                            + " of its currency.")
            long amount,

            @Schema(description = "The currency, by its ISO 4217 code: always COP.")
            String currency) {}

    /**
     * A proposed adjustment and its decision: {@code pending}, {@code approved} (with its entry), {@code rejected},
     * {@code withdrawn} by whoever proposed it, or {@code cancelled} by the system when its difference closed on its own
     * ({@code cancelReason} late or reversed).
     */
    public record ResolutionResponse(
            @Schema(description = "The adjustment's identifier.")
            UUID id,

            @Schema(description = "The identifier of the difference the adjustment resolves.")
            UUID differenceId,

            @Schema(
                    description = "Where the adjustment stands. `pending`: waiting for a decision; `approved`: its"
                            + " entry was recorded and the difference closed; `rejected`: refused, with a note;"
                            + " `withdrawn`: taken back by whoever proposed it; `cancelled`: cancelled by the system"
                            + " when the difference closed on its own.",
                    allowableValues = {"pending", "approved", "rejected", "withdrawn", "cancelled"})
            String status,

            @Schema(
                    description = "The entry's amount, the difference's amount without its sign, in the minor unit"
                            + " of its currency.")
            long amount,

            @Schema(
                    description = "The difference's amount, with its sign, in the minor unit of its currency:"
                            + " positive when the rail says there is more.")
            long effect,

            @Schema(description = "The identifier of the account the entry debits, fixed by the difference.")
            UUID debitAccountId,

            @Schema(description = "The identifier of the account the entry credits, fixed by the difference.")
            UUID creditAccountId,

            @Schema(description = "Who proposed the adjustment: a member's or an API token's identifier.")
            UUID proposedBy,

            @Schema(
                    description = "The kind of actor `proposedBy` is. `person`: a member signed in to the panel;"
                            + " `token`: an API token of the organization; `system`: the ledger itself.")
            ActorKind proposedByKind,

            @Schema(description = "When the adjustment was proposed.")
            Instant proposedAt,

            @Schema(description = "Why the adjustment was proposed, as its proposer wrote it.")
            String proposalNote,

            @Schema(
                    description =
                            "Who decided the adjustment: the member who approved or rejected it, whoever"
                                    + " withdrew it, or the nil identifier when the system cancelled it. Null while it is pending.")
            UUID decidedBy,

            @Schema(
                    description = "The kind of actor `decidedBy` is; null while the adjustment is pending. `person`:"
                            + " a member signed in to the panel; `token`: an API token of the organization; `system`: the"
                            + " ledger itself.")
            ActorKind decidedByKind,

            @Schema(description = "When the adjustment was decided; null while it is pending.")
            Instant decidedAt,

            @Schema(
                    description = "The note of the decision: the reason of a rejection, or an approval's note"
                            + " when it has one; null otherwise.")
            String decisionNote,

            @Schema(
                    description = "Why the system cancelled the adjustment; null unless it is cancelled. `late`:"
                            + " something the difference lacked arrived; `reversed`: the reversal of its line of the ledger"
                            + " arrived.",
                    allowableValues = {"late", "reversed"})
            String cancelReason,

            @Schema(
                    description = "The journal entry the approval recorded, whose origin is the adjustment; null"
                            + " unless it is approved.")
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
            @Schema(
                    description =
                            "What happened. `opened`: reconciliation opened the difference; `proposed`: an"
                                    + " adjustment was proposed; `approved`: an adjustment was approved and its entry recorded;"
                                    + " `rejected`: an adjustment was rejected; `withdrawn`: an adjustment was withdrawn;"
                                    + " `cancelled`: the system cancelled a pending adjustment; `closed`: the difference closed.",
                    allowableValues = {"opened", "proposed", "approved", "rejected", "withdrawn", "cancelled", "closed"
                    })
            String what,

            @Schema(
                    description = "Who did it: a member's or an API token's identifier, or the nil identifier for"
                            + " what the system did: opening the difference, cancelling an adjustment, closing it"
                            + " on its own.")
            UUID actor,

            @Schema(
                    description = "The kind of actor `actor` is. `person`: a member signed in to the panel; `token`:"
                            + " an API token of the organization; `system`: the ledger itself.")
            ActorKind actorKind,

            @Schema(
                    description = "The adjustment it concerns; null for `opened`, and for `closed` when"
                            + " the difference closed on its own.")
            UUID adjustmentId,

            @Schema(
                    description = "More about it: for `opened`, the difference's type; for `cancelled` and `closed`,"
                            + " how the difference closed (`adjusted`, `late` or `reversed`); null otherwise.")
            String detail,

            @Schema(description = "When it happened.") Instant at) {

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
            @Schema(description = "The difference.") DifferenceResponse difference,

            @Schema(
                    description = "The line of a file of the difference's operation when it opened, without what"
                            + " reconciliation made of it: its `role` and `openDifferenceId` are null. Null when no file"
                            + " carried one, as for `missing_in_rail`.")
            FileLineResponse fileLine,

            @Schema(
                    description = "The lines of the rail clearing account that formed the difference when it opened,"
                            + " in the order they were recorded; empty when none did, as for `missing_in_ledger`.")
            List<LedgerLineResponse> ledgerLines,

            @Schema(
                    description = "The adjusting entry an approved adjustment records for the difference, fixed by"
                            + " it, whatever the difference's status.")
            PlannedEntryResponse entry,

            @Schema(description = "The settlement file the difference was found with.")
            FileResponse file,

            @Schema(description = "The adjustments proposed for the difference, oldest first, whatever their status.")
            List<ResolutionResponse> adjustments,

            @Schema(description = "Every change of the difference, oldest first.")
            List<HistoryResponse> history,

            @Schema(
                    description = "The difference whose adjustment a `late` difference undoes; null for every other"
                            + " type.")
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
    public record ProofFileResponse(
            @Schema(description = "The settlement file's identifier.")
            UUID id,

            @Schema(description = "The file's number.") int sequence,

            @Schema(description = "The settlement date of the simulated rail the file closes.")
            LocalDate settlementDate,

            @Schema(
                    description =
                            "The end of the file's period: what the ledger recorded in 1100 from then on,"
                                    + " adjustments apart, is in transit until reconciliation matches it or puts it in a difference.")
            Instant cut) {}

    /**
     * The proof of balance: the clearing account's balance in the ledger ({@code ledgerBalance}) against the last reconciled
     * file's closing balance, plus what is in transit, minus what the open differences add up to. {@code unexplained} is
     * what the equality leaves over: always zero, and anything else is a defect. {@code reconciled} is false while no file
     * has been reconciled yet: everything is then in transit.
     */
    public record ProofResponse(
            @Schema(
                    description = "Whether a settlement file of the organization was reconciled; false before the"
                            + " first one, when the whole balance counts as in transit.")
            boolean reconciled,

            @Schema(
                    description = "The last reconciled settlement file, which the proof stands on; null before the"
                            + " first one.")
            ProofFileResponse file,

            @Schema(
                    description = "The balance of the rail clearing account (1100) in the ledger now, debits minus"
                            + " credits, in the minor unit of its currency.")
            long ledgerBalance,

            @Schema(
                    description = "The closing balance of the last reconciled file, in the minor unit of its"
                            + " currency; 0 before the first one.")
            long closingBalance,

            @Schema(
                    description = "What the ledger recorded in 1100 from the file's cut on and reconciliation has not"
                            + " matched or put in a difference yet, adjustments apart, in the minor unit of its currency;"
                            + " before the first reconciled file, the whole balance.")
            long inTransit,

            @Schema(description = "How many differences of the organization are open.")
            long openDifferences,

            @Schema(
                    description = "What the open differences add up to, each with its sign, in the minor unit"
                            + " of its currency.")
            long openAmount,

            @Schema(
                    description =
                            "What the equality leaves over, in the minor unit of its currency: `ledgerBalance`"
                                    + " minus `closingBalance` and `inTransit`, plus `openAmount`. Zero when the equality holds.")
            long unexplained,

            @Schema(description = "Whether the equality holds: true when `unexplained` is zero.")
            boolean holds,

            @Schema(description = "The currency, by its ISO 4217 code: always COP.")
            String currency,

            @Schema(description = "When the proof was read.")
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
            @Schema(
                    description = "Whether the simulated rail answered: always true, since a read the rail does not"
                            + " answer is answered 503 `rail-unavailable`.")
            boolean answered,

            @Schema(
                    description = "How many entries the rail listed after the organization's cursor, up to the"
                            + " server's limit: also those a read running at the same time took first, and one whose"
                            + " download failed or did not match its SHA-256, with those after it. Only `stored`,"
                            + " `repeated`, `conflicts` and `rejected` say what this read did.")
            int entries,

            @Schema(description = "How many new settlement files this read kept, rejected ones included.")
            int stored,

            @Schema(
                    description =
                            "How many entries brought a message kept already, with the same content: no" + " effect.")
            int repeated,

            @Schema(
                    description = "How many entries brought a message kept already, or the number of a kept"
                            + " file that is not rejected, with other content: refused.")
            int conflicts,

            @Schema(
                    description =
                            "How many of the new files this read kept were kept rejected, also counted in"
                                    + " `stored`. A file that waited and is rejected when the one before it arrives is not counted.")
            int rejected,

            @Schema(
                    description = "The number of the last mailbox entry this read went through, those another read"
                            + " took first included; the number it started after when it went through none.")
            long lastSequence) {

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
