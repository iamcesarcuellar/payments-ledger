package com.iamcesarcuellar.ledger.payouts.web;

import com.iamcesarcuellar.ledger.accounts.DocumentType;
import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import com.iamcesarcuellar.ledger.common.ids.ActorKind;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.common.privacy.Masks;
import com.iamcesarcuellar.ledger.payouts.BankAccountType;
import com.iamcesarcuellar.ledger.payouts.BankReason;
import com.iamcesarcuellar.ledger.payouts.BatchStatus;
import com.iamcesarcuellar.ledger.payouts.CreditedTo;
import com.iamcesarcuellar.ledger.payouts.Cutoff;
import com.iamcesarcuellar.ledger.payouts.DestinationStatus;
import com.iamcesarcuellar.ledger.payouts.PayoutStatus;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.DestinationBank;
import com.iamcesarcuellar.ledger.payouts.internal.BankFile;
import com.iamcesarcuellar.ledger.payouts.internal.BankFileRepository;
import com.iamcesarcuellar.ledger.payouts.internal.Batch;
import com.iamcesarcuellar.ledger.payouts.internal.BatchService.BatchDetail;
import com.iamcesarcuellar.ledger.payouts.internal.Destination;
import com.iamcesarcuellar.ledger.payouts.internal.Payout;
import com.iamcesarcuellar.ledger.payouts.internal.PayoutService.PayoutDetail;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/** Response bodies of the payouts endpoints. Amounts are integers of the minor unit of COP (centavos). */
public final class PayoutsResponses {

    private PayoutsResponses() {}

    /** A bank of the bank's directory. */
    public record BankResponse(
            @Schema(description = "The bank's code: four digits.")
            String code,

            @Schema(description = "The bank's name in the simulated bank's directory.")
            String name) {

        static BankResponse of(DestinationBank bank) {
            return new BankResponse(bank.code(), bank.name());
        }
    }

    public record BankListResponse(
            @Schema(description = "The banks the simulated bank pays to, by code.")
            List<BankResponse> items) {}

    /**
     * The holder of a destination, as the wallet had it when the destination was added; the document's number is masked,
     * whoever asks (ADR 180). Named apart from the wallet's holder, whose schema has other members (ADR 286).
     */
    @Schema(name = "DestinationHolderResponse")
    public record HolderResponse(
            @Schema(description = "The holder's name, as the wallet had it when the destination was added.")
            String name,

            @Schema(
                    description = "The kind of document. `cc`: citizenship card; `ce`: foreigner's identity "
                            + "card; `nit`: tax identification number, with its check digit; `pp`: "
                            + "passport.")
            DocumentType documentType,

            @Schema(
                    description = "The document's number, masked: four asterisks and its last characters (at "
                            + "most four, and never more than half).")
            String documentNumber) {}

    /**
     * A bank account a wallet is paid out to. {@code bankName} is the bank's name as the bank's directory gave it when
     * the account was added; it is null when the directory did not list {@code bankCode}, and the bank then rejects every
     * payout to it (RC01). {@code accountNumber} is masked, whoever asks (ADR 180): the batch file for the bank, with
     * {@code payout.batches.close}, is where it is whole.
     */
    public record DestinationResponse(
            @Schema(description = "The destination's identifier.")
            UUID id,

            @Schema(description = "The identifier of the destination's wallet.")
            UUID walletId,

            @Schema(description = "The code of the destination's bank: four digits.")
            String bankCode,

            @Schema(
                    description = "The bank's name, as the simulated bank's directory gave it when the "
                            + "destination was added; null when the directory did not list `bankCode`, and "
                            + "the simulated bank then rejects payouts to it with `RC01`.")
            String bankName,

            @Schema(
                    description = "The kind of bank account. `savings`: a savings account; `checking`: a "
                            + "checking account.")
            BankAccountType accountType,

            @Schema(
                    description = "The account's number, masked: four asterisks and its last characters (at "
                            + "most four, and never more than half). Only the batch's file carries it whole.")
            String accountNumber,

            @Schema(description = "The account's holder: the wallet's holder when the destination was added.")
            HolderResponse holder,

            @Schema(
                    description = "Where the destination stands. `active`: it takes payouts; `inactive`: "
                            + "deactivated, it takes no new payouts.")
            DestinationStatus status,

            @Schema(description = "When the destination was created.")
            Instant createdAt,

            @Schema(description = "Who added the destination: a member's identifier or an API token's.")
            UUID createdBy,

            @Schema(
                    description = "The kind of actor `createdBy` is. `person`: a member signed in to the "
                            + "panel; `token`: an API token of the organization; `system`: the ledger itself.")
            ActorKind createdByKind,

            @Schema(description = "When the destination was deactivated; null while it is active.")
            Instant deactivatedAt,

            @Schema(
                    description = "Who deactivated the destination: a member's identifier or an API token's; "
                            + "null while it is active.")
            UUID deactivatedBy,

            @Schema(
                    description = "The kind of actor `deactivatedBy` is; null while the destination is "
                            + "active. `person`: a member signed in to the panel; `token`: an API token of "
                            + "the organization; `system`: the ledger itself.")
            ActorKind deactivatedByKind) {

        DestinationResponse(
                UUID id,
                UUID walletId,
                String bankCode,
                String bankName,
                BankAccountType accountType,
                String accountNumber,
                HolderResponse holder,
                DestinationStatus status,
                Instant createdAt,
                UUID createdBy,
                Instant deactivatedAt,
                UUID deactivatedBy) {
            this(
                    id,
                    walletId,
                    bankCode,
                    bankName,
                    accountType,
                    accountNumber,
                    holder,
                    status,
                    createdAt,
                    createdBy,
                    Actors.kindOf(createdBy),
                    deactivatedAt,
                    deactivatedBy,
                    Actors.kindOf(deactivatedBy));
        }

        static DestinationResponse of(Destination destination) {
            return destination == null
                    ? null
                    : new DestinationResponse(
                            destination.id(),
                            destination.walletId(),
                            destination.bankCode(),
                            destination.bankName(),
                            destination.accountType(),
                            Masks.masked(destination.accountNumber()),
                            new HolderResponse(
                                    destination.holderName(),
                                    destination.documentType(),
                                    Masks.masked(destination.documentNumber())),
                            destination.status(),
                            destination.createdAt(),
                            destination.createdBy(),
                            destination.deactivatedAt(),
                            destination.deactivatedBy());
        }
    }

    public record DestinationListResponse(
            @Schema(description = "The wallet's destinations, newest first, active and inactive.")
            List<DestinationResponse> items) {}

    /** The wallet a payout leaves from. */
    public record PayoutWalletResponse(
            @Schema(description = "The wallet's identifier.")
            UUID id,

            @Schema(description = "The name of the wallet's holder.")
            String holderName,

            @Schema(description = "The identifier of the wallet's account in the ledger.")
            UUID accountId,

            @Schema(description = "The code of the wallet's account in the chart of accounts.")
            String accountCode) {

        static PayoutWalletResponse of(UUID walletId, WalletSummary wallet) {
            return wallet == null
                    ? new PayoutWalletResponse(walletId, null, null, null)
                    : new PayoutWalletResponse(
                            wallet.id(), wallet.holderName(), wallet.accountId(), wallet.accountCode());
        }
    }

    /**
     * One step of a payout, in the order it happened: requested, batched, sent, then paid or rejected, and returned; or
     * requested and cancelled. {@code entryId} names the entry of a step that moved money; {@code reason} is the bank's,
     * on a rejection or a return; {@code creditedTo} says where the money went back; {@code by} who did it (the system
     * actor for what the bank answered).
     */
    public record StepResponse(
            @Schema(
                    description = "The step. `requested`: the payout was requested and its amount left the "
                            + "wallet; `cancelled`: it was cancelled before any batch, and its amount went "
                            + "back; `batched`: a cut put it in a batch; `sent`: the simulated bank "
                            + "acknowledged the batch's file; `paid`: the simulated bank paid it; "
                            + "`rejected`: the simulated bank rejected it, and its amount went back; "
                            + "`returned`: the simulated bank returned it after paying it, and its amount "
                            + "went back.")
            PayoutStatus step,

            @Schema(description = "When the step happened.") Instant at,

            @Schema(
                    description = "The identifier of the entry the step recorded; null on `batched` and "
                            + "`sent`, which move no money.")
            UUID entryId,

            @Schema(
                    description = "The simulated bank's reason, on `rejected` and `returned`; null on the "
                            + "other steps. `AC01`: incorrect account number; `AC04`: closed account; "
                            + "`AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank "
                            + "identifier; `MS03`: reason not specified, which the ledger also keeps for "
                            + "any other code or none.")
            BankReason reason,

            @Schema(
                    description = "Where the amount went back, on `cancelled`, `rejected` and `returned`; "
                            + "null on the other steps. `wallet`: to the payout's wallet; "
                            + "`payouts_to_return`: to payouts to return (2700), because the wallet was "
                            + "closed.")
            CreditedTo creditedTo,

            @Schema(
                    description = "Who took the step: on `requested` and `cancelled`, whoever requested or "
                            + "cancelled the payout; on `paid`, `rejected` and `returned`, the nil UUID for "
                            + "the system; null on `batched` and `sent`.")
            UUID by,

            @Schema(
                    description = "The kind of actor `by` is; null when `by` is. `person`: a member signed in "
                            + "to the panel; `token`: an API token of the organization; `system`: the "
                            + "ledger itself, for what the simulated bank answered.")
            ActorKind byKind,

            @Schema(description = "The identifier of the payout's batch, on `batched` and `sent`; null otherwise.")
            UUID batchId,

            @Schema(
                    description = "The number of the payout's batch in the organization, on `batched` and "
                            + "`sent`; null otherwise.")
            Integer batchNumber) {

        StepResponse(
                PayoutStatus step,
                Instant at,
                UUID entryId,
                BankReason reason,
                CreditedTo creditedTo,
                UUID by,
                UUID batchId,
                Integer batchNumber) {
            this(step, at, entryId, reason, creditedTo, by, Actors.kindOf(by), batchId, batchNumber);
        }
    }

    /** What one transaction of the bank's files said of the payout, and what it did: applied, repeated, contradictory or waiting. */
    public record BankAnswerResponse(
            @Schema(
                    description = "What the simulated bank said. `paid`: it paid the payout; `rejected`: it "
                            + "rejected it; `returned`: it returned it after paying it.",
                    allowableValues = {"paid", "rejected", "returned"})
            String answer,

            @Schema(
                    description = "The simulated bank's reason for a rejection or a return; null for "
                            + "`paid`. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: "
                            + "blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank "
                            + "identifier; `MS03`: reason not specified, which the ledger also keeps for "
                            + "any other code or none.")
            BankReason reason,

            @Schema(
                    description = "What the answer did. `applied`: it moved the payout a step; `repeated`: "
                            + "the payout had that answer already, and nothing changed; `contradictory`: it "
                            + "contradicts how the payout ended, and nothing changed; `waiting`: a return "
                            + "of a payout the ledger has not seen paid yet; the ledger applies it once the "
                            + "payment is recorded, and this answer keeps reading `waiting`.",
                    allowableValues = {"applied", "repeated", "contradictory", "waiting"})
            String outcome,

            @Schema(description = "When the ledger recorded the answer.")
            Instant recordedAt) {

        static BankAnswerResponse of(BankFileRepository.Answer answer) {
            return new BankAnswerResponse(
                    answer.answer(),
                    answer.reason() == null ? null : BankReason.fromCode(answer.reason()),
                    answer.outcome(),
                    answer.recordedAt());
        }
    }

    /** A return of the bank that waits for the payout to be paid, because the bank's report of the payment has not arrived. */
    public record WaitingReturnResponse(
            @Schema(
                    description = "The simulated bank's reason for the return. `AC01`: incorrect account "
                            + "number; `AC04`: closed account; `AC06`: blocked account; `AM04`: "
                            + "insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not "
                            + "specified, which the ledger also keeps for any other code or none.")
            BankReason reason,

            @Schema(description = "When the ledger set the return aside to wait for the payment.")
            Instant receivedAt) {}

    /**
     * A payout. Its money left the wallet when it was requested and sits in 2300 (payouts in transit) until the bank
     * answers. {@code reason} is the bank's reason for a rejection or a return; {@code creditedTo} where the money went
     * back. {@code steps} is its timeline. One payout read on its own also carries {@code bankAnswers} and, when a return
     * of the bank waits for its payment, {@code waitingReturn}.
     */
    public record PayoutResponse(
            @Schema(description = "The payout's identifier.")
            UUID id,

            @Schema(
                    description = "Where the payout stands. `requested`: waiting for a batch, its amount "
                            + "already out of the wallet; `cancelled`: cancelled before any batch, its "
                            + "amount given back; `batched`: in a batch whose file the simulated bank has "
                            + "not acknowledged yet; `sent`: in a batch the simulated bank acknowledged, "
                            + "waiting for its answer; `paid`: paid by the simulated bank; `rejected`: "
                            + "rejected by the simulated bank, its amount given back; `returned`: returned "
                            + "by the simulated bank after it paid it, its amount given back.")
            PayoutStatus status,

            @Schema(description = "The payout's amount, in the minor unit of its currency.")
            long amount,

            @Schema(description = "The currency, by its ISO 4217 code: always COP.")
            String currency,

            @Schema(description = "The wallet the payout's amount left, as it is now.")
            PayoutWalletResponse wallet,

            @Schema(description = "The bank account the payout goes to, as it is now.")
            DestinationResponse destination,

            @Schema(
                    description = "The simulated bank's reason, on a rejected or returned payout; null "
                            + "otherwise. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: "
                            + "blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank "
                            + "identifier; `MS03`: reason not specified, which the ledger also keeps for "
                            + "any other code or none.")
            BankReason reason,

            @Schema(
                    description = "Where the amount went back, on a cancelled, rejected or returned payout; "
                            + "null otherwise. `wallet`: to the payout's wallet; `payouts_to_return`: to "
                            + "payouts to return (2700), because the wallet was closed.")
            CreditedTo creditedTo,

            @Schema(description = "When the payout was requested.")
            Instant requestedAt,

            @Schema(description = "Who requested the payout: a member's identifier or an API token's.")
            UUID requestedBy,

            @Schema(
                    description = "The kind of actor `requestedBy` is. `person`: a member signed in to the "
                            + "panel; `token`: an API token of the organization; `system`: the ledger itself.")
            ActorKind requestedByKind,

            @Schema(
                    description = "The identifier of the payout's batch; null until a cut takes the payout, "
                            + "and on a cancelled one.")
            UUID batchId,

            @Schema(
                    description = "The number of the payout's batch in the organization; null until a cut "
                            + "takes the payout, and on a cancelled one.")
            Integer batchNumber,

            @Schema(
                    description = "The payout's place in its batch's file, from 1; null until a cut takes the "
                            + "payout, and on a cancelled one.")
            Integer batchPosition,

            @Schema(
                    description = "The payout's steps, oldest first: `requested`, then `cancelled`, or "
                            + "`batched` and `sent`, then `paid` or `rejected`, and `returned` after "
                            + "`paid`.")
            List<StepResponse> steps,

            @Schema(
                    description = "What the simulated bank's files said of the payout, oldest first. Only a "
                            + "payout read on its own, by `GET /api/v1/payouts/{payoutId}` or its "
                            + "cancellation, carries them; elsewhere the list is empty.")
            List<BankAnswerResponse> bankAnswers,

            @Schema(
                    description = "A return of the simulated bank that waits for the payout's payment to be "
                            + "recorded, because the bank's report of the payment has not arrived; null "
                            + "when none waits. Only a payout read on its own carries it.")
            WaitingReturnResponse waitingReturn) {

        PayoutResponse(
                UUID id,
                PayoutStatus status,
                long amount,
                String currency,
                PayoutWalletResponse wallet,
                DestinationResponse destination,
                BankReason reason,
                CreditedTo creditedTo,
                Instant requestedAt,
                UUID requestedBy,
                UUID batchId,
                Integer batchNumber,
                Integer batchPosition,
                List<StepResponse> steps,
                List<BankAnswerResponse> bankAnswers,
                WaitingReturnResponse waitingReturn) {
            this(
                    id,
                    status,
                    amount,
                    currency,
                    wallet,
                    destination,
                    reason,
                    creditedTo,
                    requestedAt,
                    requestedBy,
                    Actors.kindOf(requestedBy),
                    batchId,
                    batchNumber,
                    batchPosition,
                    steps,
                    bankAnswers,
                    waitingReturn);
        }

        static PayoutResponse of(PayoutDetail detail) {
            Payout payout = detail.payout();
            return new PayoutResponse(
                    payout.id(),
                    payout.status(),
                    payout.amount(),
                    payout.currency(),
                    PayoutWalletResponse.of(payout.walletId(), detail.wallet()),
                    DestinationResponse.of(detail.destination()),
                    payout.reason(),
                    payout.creditedTo(),
                    payout.requestedAt(),
                    payout.requestedBy(),
                    payout.batchId(),
                    detail.batchNumber(),
                    payout.batchPosition(),
                    steps(payout, detail.batchNumber()),
                    detail.answers().stream().map(BankAnswerResponse::of).toList(),
                    detail.waitingReturn() == null
                            ? null
                            : new WaitingReturnResponse(
                                    detail.waitingReturn().reason(),
                                    detail.waitingReturn().receivedAt()));
        }

        private static List<StepResponse> steps(Payout payout, Integer batchNumber) {
            List<StepResponse> steps = new ArrayList<>();
            steps.add(new StepResponse(
                    PayoutStatus.REQUESTED,
                    payout.requestedAt(),
                    payout.requestEntryId(),
                    null,
                    null,
                    payout.requestedBy(),
                    null,
                    null));
            if (payout.cancelledAt() != null) {
                steps.add(new StepResponse(
                        PayoutStatus.CANCELLED,
                        payout.cancelledAt(),
                        payout.cancellationEntryId(),
                        null,
                        payout.creditedTo(),
                        payout.cancelledBy(),
                        null,
                        null));
            }
            if (payout.batchedAt() != null) {
                steps.add(new StepResponse(
                        PayoutStatus.BATCHED,
                        payout.batchedAt(),
                        null,
                        null,
                        null,
                        null,
                        payout.batchId(),
                        batchNumber));
            }
            if (payout.sentAt() != null) {
                steps.add(new StepResponse(
                        PayoutStatus.SENT, payout.sentAt(), null, null, null, null, payout.batchId(), batchNumber));
            }
            if (payout.paidAt() != null) {
                steps.add(new StepResponse(
                        PayoutStatus.PAID,
                        payout.paidAt(),
                        payout.settlementEntryId(),
                        null,
                        null,
                        com.iamcesarcuellar.ledger.common.ids.Actors.SYSTEM,
                        null,
                        null));
            }
            if (payout.rejectedAt() != null) {
                steps.add(new StepResponse(
                        PayoutStatus.REJECTED,
                        payout.rejectedAt(),
                        payout.rejectionEntryId(),
                        payout.reason(),
                        payout.creditedTo(),
                        com.iamcesarcuellar.ledger.common.ids.Actors.SYSTEM,
                        null,
                        null));
            }
            if (payout.returnedAt() != null) {
                steps.add(new StepResponse(
                        PayoutStatus.RETURNED,
                        payout.returnedAt(),
                        payout.returnEntryId(),
                        payout.reason(),
                        payout.creditedTo(),
                        com.iamcesarcuellar.ledger.common.ids.Actors.SYSTEM,
                        null,
                        null));
            }
            return steps;
        }
    }

    /** {@code nextCursor} is null on the last page; pass it as {@code cursor} to get the next one. */
    public record PayoutPageResponse(
            @Schema(description = "The page's payouts, newest first.")
            List<PayoutResponse> items,

            @Schema(description = "The cursor of the next page, passed back as `cursor`; null on the last page.")
            String nextCursor) {}

    /** A batch's file: its name, its type (pain.001.001.09), its message identifier, its SHA-256 in hexadecimal and its size. */
    public record BatchFileResponse(
            @Schema(
                    description = "The file's name: `payouts-`, the batch's number padded with zeros to six "
                            + "digits, a hyphen, the day of the cut in the America/Bogota time zone as "
                            + "YYYYMMDD, and `.xml`.")
            String name,

            @Schema(
                    description = "The file's message type: always `pain.001.001.09`.",
                    allowableValues = {"pain.001.001.09"})
            String type,

            @Schema(description = "The message's identifier in the file: the batch's identifier without hyphens.")
            String messageId,

            @Schema(description = "The file's SHA-256, in lowercase hexadecimal.")
            String sha256,

            @Schema(description = "The file's size, in bytes.")
            int size) {}

    /**
     * A batch of payouts: its number in the organization, how it was cut, its count and control sum (what its payouts add
     * up to), its file, and how its sending goes. Closed until the bank acknowledges its file (sent), answered once every
     * payout in it has the bank's answer.
     */
    public record BatchResponse(
            @Schema(description = "The batch's identifier.") UUID id,

            @Schema(
                    description = "The batch's number in the organization: 1 for its first batch, and one "
                            + "more for each batch after it.")
            int number,

            @Schema(
                    description = "Where the batch stands. `closed`: cut, its file built and not yet "
                            + "acknowledged by the simulated bank; `sent`: the simulated bank acknowledged "
                            + "its file; `answered`: every payout in it has the simulated bank's answer.")
            BatchStatus status,

            @Schema(
                    description = "How the batch was cut. `scheduled`: by the ledger at the scheduled cutoff, "
                            + "Monday to Friday at 15:00 in the America/Bogota time zone unless configured "
                            + "otherwise; `manual`: through `POST /api/v1/payouts/batches`.")
            Cutoff cutoff,

            @Schema(description = "When the batch was cut.") Instant closedAt,

            @Schema(
                    description = "Who cut the batch: for a manual cut, a member's identifier or an API "
                            + "token's; for a scheduled one, the nil UUID for the system.")
            UUID closedBy,

            @Schema(
                    description = "The kind of actor `closedBy` is. `person`: a member signed in to the "
                            + "panel; `token`: an API token of the organization; `system`: the ledger "
                            + "itself, at the scheduled cutoff.")
            ActorKind closedByKind,

            @Schema(
                    description = "How many payouts the batch holds: from 1 to the batch size, 500 unless "
                            + "configured otherwise.")
            int payoutCount,

            @Schema(description = "What the batch's payouts add up to, in the minor unit of its currency.")
            long controlSum,

            @Schema(description = "The currency, by its ISO 4217 code: always COP.")
            String currency,

            @Schema(description = "The batch's file, built once when the batch was cut; it never changes.")
            BatchFileResponse file,

            @Schema(description = "When the simulated bank acknowledged the batch's file; null while it is `closed`.")
            Instant sentAt,

            @Schema(
                    description = "The identifier the simulated bank gave the file when it acknowledged it; "
                            + "null while the batch is `closed`.")
            String bankFileId,

            @Schema(
                    description = "How many times the ledger has tried to send the file, the attempt the "
                            + "simulated bank acknowledged included.")
            int sendAttempts,

            @Schema(description = "When the ledger last tried to send the file; null before the first attempt.")
            Instant lastAttemptAt,

            @Schema(
                    description = "Why the latest attempt to send the file failed; null unless it did. It "
                            + "starts with `refused` (the simulated bank refused the file), `no_answer` "
                            + "(no usable answer came) or `failed` (the ledger could not send it), then a "
                            + "colon and a detail; at most 300 characters.")
            String lastError,

            @Schema(
                    description = "How many times the ledger has asked the simulated bank how the batch "
                            + "stands. It asks about a `sent` batch from 1 minute after sending it, and no more "
                            + "often than once every 30 seconds, unless configured otherwise.")
            int statusQueries,

            @Schema(description = "When every payout of the batch had the simulated bank's answer; null until then.")
            Instant answeredAt) {

        static BatchResponse of(Batch batch) {
            return new BatchResponse(
                    batch.id(),
                    batch.number(),
                    batch.status(),
                    batch.cutoff(),
                    batch.closedAt(),
                    batch.closedBy(),
                    Actors.kindOf(batch.closedBy()),
                    batch.payoutCount(),
                    batch.controlSum(),
                    batch.currency(),
                    new BatchFileResponse(
                            batch.fileName(),
                            batch.fileType(),
                            batch.messageId(),
                            HexFormat.of().formatHex(batch.fileSha256()),
                            batch.fileSize()),
                    batch.sentAt(),
                    batch.bankFileId(),
                    batch.sendAttempts(),
                    batch.lastAttemptAt(),
                    batch.lastError(),
                    batch.statusQueries(),
                    batch.answeredAt());
        }
    }

    public record BatchPageResponse(
            @Schema(description = "The page's batches, newest first.")
            List<BatchResponse> items,

            @Schema(description = "The cursor of the next page, passed back as `cursor`; null on the last page.")
            String nextCursor) {}

    /**
     * The batches one cut made; empty when no payout waited for a batch, or when every one that waited was cancelled or
     * taken by another cut first.
     */
    public record BatchListResponse(
            @Schema(
                    description = "The batches the cut made, by number; empty when no payout waited, or each "
                            + "one was cancelled or taken by another cut meanwhile.")
            List<BatchResponse> items) {}

    /** A file the bank published about a batch's payouts, as the ledger took it: its type, message, SHA-256 and status. */
    public record BankFileResponse(
            @Schema(description = "The file's identifier in the ledger.")
            UUID id,

            @Schema(description = "The identifier the simulated bank gave the file.")
            String bankFileId,

            @Schema(description = "The file's place in the organization's outbox at the simulated bank, from 1.")
            long sequence,

            @Schema(
                    description = "The file's message type. `pain.002.001.10`: a status report, which pays or "
                            + "rejects a batch's payouts; `camt.054.001.08`: a notice of payouts returned "
                            + "after they were paid.",
                    allowableValues = {"pain.002.001.10", "camt.054.001.08"})
            String type,

            @Schema(
                    description = "The message's identifier, as the simulated bank wrote it; two files with "
                            + "the same one are copies of one message.")
            String messageId,

            @Schema(description = "The file's SHA-256, in lowercase hexadecimal.")
            String sha256,

            @Schema(
                    description = "What the ledger did with the file. `received`: kept, with some of its "
                            + "transactions not recorded yet; `applied`: every transaction of it recorded; "
                            + "`repeated`: a copy of a message the ledger had applied already, with no "
                            + "effect.",
                    allowableValues = {"received", "applied", "repeated"})
            String status,

            @Schema(description = "When the ledger took the file from the simulated bank's outbox.")
            Instant receivedAt,

            @Schema(description = "When the ledger finished with the file; null while it is `received`.")
            Instant appliedAt) {

        static BankFileResponse of(BankFile file) {
            return new BankFileResponse(
                    file.id(),
                    file.bankFileId(),
                    file.sequence(),
                    file.fileType(),
                    file.messageId(),
                    HexFormat.of().formatHex(file.sha256()),
                    file.status(),
                    file.receivedAt(),
                    file.appliedAt());
        }
    }

    /** A batch with its payouts in the order of its file, and the bank's files that answered them. */
    public record BatchDetailResponse(
            @Schema(description = "The batch.") BatchResponse batch,

            @Schema(
                    description = "The batch's payouts, in the order of its file. They carry no answers of "
                            + "the simulated bank: read a payout on its own for them.")
            List<PayoutResponse> payouts,

            @Schema(
                    description = "The simulated bank's files that answered the batch's payouts, in the order "
                            + "the simulated bank published them; empty until the first answer is recorded.")
            List<BankFileResponse> bankFiles) {

        static BatchDetailResponse of(BatchDetail detail) {
            return new BatchDetailResponse(
                    BatchResponse.of(detail.batch()),
                    detail.payouts().stream().map(PayoutResponse::of).toList(),
                    detail.answers().stream().map(BankFileResponse::of).toList());
        }
    }
}
