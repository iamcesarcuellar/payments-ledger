package com.iamcesarcuellar.ledger.payouts.bank;

import com.iamcesarcuellar.ledger.accounts.DocumentType;
import com.iamcesarcuellar.ledger.payouts.BankAccountType;
import com.iamcesarcuellar.ledger.payouts.BankReason;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The ledger's own view of the bank that pays payouts, whatever the bank is. The only adapter is the bank of this
 * repository's simulator ({@code bank.simulator}); nothing else in the module knows its files, its signatures or its
 * address, so changing banks is writing another adapter. Every call goes over the network and may get no answer:
 * callers never hold a database transaction open while they wait, and an answer that never came is an outcome of its
 * own, never an exception. The bank answers batches when it closes its business day; the ledger takes the answers
 * from the bank's outbox by cursor and asks about a batch whose answer is missing (ADR 62).
 */
public interface PayoutBank {

    /** The banks the bank pays to, by code; empty when the bank did not answer. */
    List<DestinationBank> directory(String participantId);

    /**
     * The file of a batch, built from the batch alone so that it never changes: the same batch gives the same bytes.
     * It carries the number of payouts and their control sum and, per payout, its identifier, its amount and its
     * destination.
     */
    BatchFile batchFile(BatchToPay batch);

    /** Sends a batch's file: the bank acknowledges it (the same file again answers the same), refuses it, or does not answer. */
    Upload upload(String participantId, BatchFile file);

    /** The files the bank published for the participant after {@code after}, oldest first; null when it did not answer. */
    List<PublishedFile> outbox(String participantId, long after, int limit);

    /** One published file's bytes; null when the bank did not answer. */
    byte[] download(String participantId, String fileId);

    /** What a published file says, or null when it is not a file this adapter reads. */
    BankAnswers read(String fileType, byte[] content);

    /** How a batch stands at the bank; a report the bank held back is published when asked. */
    BatchState batchState(String participantId, String messageId);

    /** A bank the bank pays to. */
    record DestinationBank(String code, String name) {}

    /** A batch to pay, as it was cut: every figure the file carries. */
    record BatchToPay(
            String messageId,
            int number,
            String participantId,
            Instant closedAt,
            LocalDate requestedDate,
            String currency,
            long controlSum,
            List<PayoutToPay> payouts) {}

    /** One payout of a batch, with its destination as it was added: the bank, the account and its holder. */
    record PayoutToPay(
            UUID payoutId,
            int position,
            long amount,
            String bankCode,
            BankAccountType accountType,
            String accountNumber,
            String holderName,
            DocumentType documentType,
            String documentNumber) {}

    /** A batch's file: its message identifier, a name, its type and its bytes. */
    record BatchFile(String messageId, String name, String type, byte[] content) {}

    /** What the bank did with an uploaded file. */
    record Upload(Result result, String fileId, String detail) {

        public enum Result {
            /** The bank has the file (the first time or again): {@code fileId} is its identifier there. */
            ACKNOWLEDGED,
            /** The bank refused the file: another file with the same message, or one it cannot read. */
            REFUSED,
            /** The bank did not answer: the file may or may not be there, and is sent again. */
            NO_ANSWER
        }
    }

    /** A file in the bank's outbox: its identifier there, its place in the outbox, its type, its message and its SHA-256. */
    record PublishedFile(
            String fileId, long sequence, String type, String messageId, String sha256, Instant createdAt) {}

    /** What a published file says: a status report of a batch, or a notice of payouts returned after being paid. */
    record BankAnswers(Kind kind, String messageId, String originalMessageId, List<TransactionAnswer> transactions) {

        public enum Kind {
            STATUS_REPORT,
            RETURN_NOTICE
        }
    }

    /** One transaction of a bank's file: the payout's end-to-end identifier and what the bank did with it. */
    record TransactionAnswer(int position, String endToEndId, Answer answer, BankReason reason, Long amount) {

        public enum Answer {
            PAID,
            REJECTED,
            RETURNED
        }
    }

    /** How a batch stands at the bank. */
    record BatchState(State state, boolean recovered) {

        public enum State {
            /** The bank has the batch and has not published its report yet. */
            PENDING,
            /** The batch's report is in the outbox. */
            ANSWERED,
            /** The bank has no batch with that message. */
            UNKNOWN,
            /** The bank did not answer. */
            NO_ANSWER
        }
    }
}
