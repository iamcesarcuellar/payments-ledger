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
    public record BankResponse(String code, String name) {

        static BankResponse of(DestinationBank bank) {
            return new BankResponse(bank.code(), bank.name());
        }
    }

    public record BankListResponse(List<BankResponse> items) {}

    /**
     * The holder of a destination, as the wallet had it when the destination was added; the document's number is masked,
     * whoever asks (ADR 180). Named apart from the wallet's holder, whose schema has other members (ADR 286).
     */
    @Schema(name = "DestinationHolderResponse")
    public record HolderResponse(String name, DocumentType documentType, String documentNumber) {}

    /**
     * A bank account a wallet is paid out to. {@code bankName} is the bank's name as the bank's directory gave it when
     * the account was added; it is empty when the directory did not list {@code bankCode}, and the bank then rejects every
     * payout to it (RC01). {@code accountNumber} is masked, whoever asks (ADR 180): the batch file for the bank, with
     * {@code payout.batches.close}, is where it is whole.
     */
    public record DestinationResponse(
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
            ActorKind createdByKind,
            Instant deactivatedAt,
            UUID deactivatedBy,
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

    public record DestinationListResponse(List<DestinationResponse> items) {}

    /** The wallet a payout leaves from. */
    public record PayoutWalletResponse(UUID id, String holderName, UUID accountId, String accountCode) {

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
            PayoutStatus step,
            Instant at,
            UUID entryId,
            BankReason reason,
            CreditedTo creditedTo,
            UUID by,
            ActorKind byKind,
            UUID batchId,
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
    public record BankAnswerResponse(String answer, BankReason reason, String outcome, Instant recordedAt) {

        static BankAnswerResponse of(BankFileRepository.Answer answer) {
            return new BankAnswerResponse(
                    answer.answer(),
                    answer.reason() == null ? null : BankReason.fromCode(answer.reason()),
                    answer.outcome(),
                    answer.recordedAt());
        }
    }

    /** A return of the bank that waits for the payout to be paid, because the bank's report of the payment has not arrived. */
    public record WaitingReturnResponse(BankReason reason, Instant receivedAt) {}

    /**
     * A payout. Its money left the wallet when it was requested and sits in 2300 (payouts in transit) until the bank
     * answers. {@code reason} is the bank's reason for a rejection or a return; {@code creditedTo} where the money went
     * back. {@code steps} is its timeline. One payout read on its own also carries {@code bankAnswers} and, when a return
     * of the bank waits for its payment, {@code waitingReturn}.
     */
    public record PayoutResponse(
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
            ActorKind requestedByKind,
            UUID batchId,
            Integer batchNumber,
            Integer batchPosition,
            List<StepResponse> steps,
            List<BankAnswerResponse> bankAnswers,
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

    /** {@code nextCursor} is absent on the last page; pass it as {@code cursor} to get the next one. */
    public record PayoutPageResponse(List<PayoutResponse> items, String nextCursor) {}

    /** A batch's file: its name, its type (pain.001.001.09), its message identifier, its SHA-256 in hexadecimal and its size. */
    public record BatchFileResponse(String name, String type, String messageId, String sha256, int size) {}

    /**
     * A batch of payouts: its number in the organization, how it was cut, its count and control sum (what its payouts add
     * up to), its file, and how its sending goes. Closed until the bank acknowledges its file (sent), answered once every
     * payout in it has the bank's answer.
     */
    public record BatchResponse(
            UUID id,
            int number,
            BatchStatus status,
            Cutoff cutoff,
            Instant closedAt,
            UUID closedBy,
            ActorKind closedByKind,
            int payoutCount,
            long controlSum,
            String currency,
            BatchFileResponse file,
            Instant sentAt,
            String bankFileId,
            int sendAttempts,
            Instant lastAttemptAt,
            String lastError,
            int statusQueries,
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

    public record BatchPageResponse(List<BatchResponse> items, String nextCursor) {}

    /** The batches one cut made; empty when no payout waited for a batch. */
    public record BatchListResponse(List<BatchResponse> items) {}

    /** A file the bank published about a batch's payouts, as the ledger took it: its type, message, SHA-256 and status. */
    public record BankFileResponse(
            UUID id,
            String bankFileId,
            long sequence,
            String type,
            String messageId,
            String sha256,
            String status,
            Instant receivedAt,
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
            BatchResponse batch, List<PayoutResponse> payouts, List<BankFileResponse> bankFiles) {

        static BatchDetailResponse of(BatchDetail detail) {
            return new BatchDetailResponse(
                    BatchResponse.of(detail.batch()),
                    detail.payouts().stream().map(PayoutResponse::of).toList(),
                    detail.answers().stream().map(BankFileResponse::of).toList());
        }
    }
}
