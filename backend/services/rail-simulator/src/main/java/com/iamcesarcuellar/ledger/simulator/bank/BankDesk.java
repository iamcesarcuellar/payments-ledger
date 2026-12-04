package com.iamcesarcuellar.ledger.simulator.bank;

import com.iamcesarcuellar.ledger.common.database.DatabaseRefusals;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What a client asks of the simulated bank, each request already verified as signed by its participant (ADR 42, 67):
 * sending a batch file, reading its outbox from a cursor, downloading a published file and asking how a batch stands;
 * and, from the simulator's own API, deposits into its account. A client only ever sees and touches what is its own,
 * and gets its account the first time it needs one.
 */
@Service
public class BankDesk {

    /** The unique index that lets a participant's message be received once. */
    static final String FILE_RECEIVED_ONCE = "files_received_once";
    /** The unique constraint of a participant's batches by their message. */
    static final String BATCH_MESSAGE_KEY = "batches_message_unique";
    /** The unique constraint of a participant's deposits by their reference. */
    static final String DEPOSIT_REFERENCE_KEY = "deposits_reference_unique";

    /** What the bank answers to a batch file: the file it keeps and the business date it arrived on. */
    public record Receipt(
            BankRepository.File file, LocalDate businessDate, int transactions, long controlSum, boolean created) {}

    /** How a batch stands: received (waiting for its close), or processed with its report published or not yet. */
    public record BatchState(
            String messageId,
            String status,
            LocalDate businessDate,
            LocalDate processedOn,
            boolean reportPublished,
            boolean recovered) {}

    /** A deposit as written, and whether this request wrote it. */
    public record DepositResult(BankRepository.Deposit deposit, boolean created) {}

    private final BankRepository bank;
    private final BankMetrics metrics;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public BankDesk(
            BankRepository bank, BankMetrics metrics, PlatformTransactionManager transactionManager, Clock clock) {
        this.bank = bank;
        this.metrics = metrics;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * Receives a batch file. The same message with the same bytes answers the same receipt and is not received twice;
     * the same message with other bytes is refused. The file arrives on the current business date, read under a shared
     * lock, so that it is decided by that day's close, or by the next one when a close is running.
     */
    public Receipt receive(String participantId, byte[] content) {
        BankMessages.Batch batch = BankMessages.readBatch(content);
        if (batch == null) {
            metrics.fileReceived("invalid");
            throw BankProblems.fileInvalid();
        }
        byte[] sha256 = sha256(content);
        try {
            Receipt receipt = transactions.execute(status -> {
                Instant now = now();
                bank.ensureAccount(participantId, now);
                LocalDate date = bank.businessDateShared();
                Optional<BankRepository.File> existing = bank.receivedFile(participantId, batch.messageId());
                if (existing.isPresent()) {
                    return same(existing.get(), sha256, batch);
                }
                UUID fileId = Ids.newId(now);
                UUID batchId = Ids.newId(now);
                bank.insertFile(
                        fileId,
                        participantId,
                        "received",
                        BankMessages.PAIN_001,
                        batch.messageId(),
                        sha256,
                        content,
                        date,
                        now,
                        batchId,
                        null,
                        null,
                        false,
                        List.of());
                bank.insertBatch(
                        batchId,
                        participantId,
                        fileId,
                        batch.messageId(),
                        batch.paymentInfoId(),
                        date,
                        now,
                        batch.transactions().size(),
                        batch.declaredSum());
                for (BankMessages.Transaction transaction : batch.transactions()) {
                    bank.insertTransaction(Ids.newId(now), batchId, participantId, transaction);
                }
                return new Receipt(
                        bank.file(fileId).orElseThrow(),
                        date,
                        batch.transactions().size(),
                        batch.declaredSum(),
                        true);
            });
            metrics.fileReceived(receipt.created() ? "received" : "repeated");
            return receipt;
        } catch (DuplicateKeyException refused) {
            // The same message, sent twice at once; any other key is not this case (ADR 206).
            if (!DatabaseRefusals.by(refused, FILE_RECEIVED_ONCE) && !DatabaseRefusals.by(refused, BATCH_MESSAGE_KEY)) {
                throw refused;
            }
            Receipt receipt = transactions.execute(status ->
                    same(bank.receivedFile(participantId, batch.messageId()).orElseThrow(), sha256, batch));
            metrics.fileReceived("repeated");
            return receipt;
        }
    }

    private Receipt same(BankRepository.File existing, byte[] sha256, BankMessages.Batch batch) {
        if (!MessageDigest.isEqual(existing.sha256(), sha256)) {
            metrics.fileReceived("conflict");
            throw BankProblems.fileConflict(batch.messageId());
        }
        return new Receipt(
                existing, existing.businessDate(), batch.transactions().size(), batch.declaredSum(), false);
    }

    /** The client's outbox after a place in it, in order. */
    public List<BankRepository.File> outbox(String participantId, long after, int limit) {
        return bank.outbox(participantId, after, limit);
    }

    /** A published file of the client's outbox, its bytes. */
    public Optional<byte[]> download(String participantId, UUID fileId) {
        return bank.file(fileId)
                .filter(file -> file.participantId().equals(participantId) && file.sequence() != null)
                .flatMap(file -> bank.content(fileId));
    }

    /**
     * How a batch of the client stands. A report the bank held back (a lost report) is published now, into the outbox,
     * and the answer says it was recovered; a report due at a later close (a late report) waits for it.
     */
    public Optional<BatchState> batchState(String participantId, String messageId) {
        return transactions.execute(status -> {
            Optional<BankRepository.Batch> found = bank.batch(participantId, messageId);
            if (found.isEmpty()) {
                return Optional.<BatchState>empty();
            }
            BankRepository.Batch batch = found.get();
            boolean recovered = false;
            boolean published = false;
            for (BankRepository.File report : bank.reportsOf(batch.id())) {
                if (report.sequence() != null) {
                    published = true;
                } else if (report.withheld()) {
                    Instant now = now();
                    bank.publish(report.id(), bank.nextSequence(participantId, now), now);
                    metrics.filePublished(report.fileType(), "recovered");
                    published = true;
                    recovered = true;
                }
            }
            return Optional.of(new BatchState(
                    batch.messageId(),
                    batch.status(),
                    batch.businessDate(),
                    batch.processedOn(),
                    published,
                    recovered));
        });
    }

    /**
     * Deposits into the client's account, opened the first time it is needed. A reference is used once per account: the
     * same reference and amount answer the same deposit; another amount is refused.
     */
    public DepositResult deposit(String participantId, String reference, long amount) {
        try {
            return transactions.execute(status -> {
                Instant now = now();
                bank.ensureAccount(participantId, now);
                LocalDate date = bank.businessDateShared();
                BankRepository.Deposit deposit =
                        new BankRepository.Deposit(Ids.newId(now), participantId, reference, amount, date, now);
                if (bank.insertDeposit(deposit)) {
                    bank.credit(participantId, amount, now);
                    metrics.deposited();
                    return new DepositResult(deposit, true);
                }
                return existing(participantId, reference, amount);
            });
        } catch (DuplicateKeyException refused) {
            // The same deposit, asked twice at once; any other key is not this case (ADR 206).
            if (!DatabaseRefusals.by(refused, DEPOSIT_REFERENCE_KEY)) {
                throw refused;
            }
            return transactions.execute(status -> existing(participantId, reference, amount));
        }
    }

    private DepositResult existing(String participantId, String reference, long amount) {
        BankRepository.Deposit existing = bank.deposit(participantId, reference).orElseThrow();
        if (existing.amount() != amount) {
            throw BankProblems.depositReferenceReused(reference);
        }
        return new DepositResult(existing, false);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    static byte[] sha256(byte[] content) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(content);
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
