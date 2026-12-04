package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.common.database.DatabaseRefusals;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.payouts.PayoutStatus;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.BankAnswers;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.BatchState;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.PublishedFile;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.TransactionAnswer;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.Upload;
import com.iamcesarcuellar.ledger.payouts.internal.BankFileRepository.Cursor;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The worker's exchange of files with the bank (ADR 62), each step outside any transaction while the bank is asked and
 * in short transactions of its own around it:
 *
 * <ol>
 *   <li><b>Send.</b> Every closed batch's file goes to the bank, the same bytes every time; the batch is sent once the
 *       bank acknowledges it, and a batch whose sending failed is sent again with the same file.</li>
 *   <li><b>Take.</b> Each organization's outbox at the bank is read from its cursor; each file is downloaded, checked
 *       against its SHA-256 and kept whole, and the cursor moves past it in the same transaction.</li>
 *   <li><b>Apply.</b> Each file kept is applied once, transaction by transaction (ADR 64); a copy of a message already
 *       applied is repeated; a batch whose payouts all have an answer becomes answered.</li>
 *   <li><b>Ask.</b> About a batch sent a while ago and still unanswered, the worker asks the bank; a report the bank
 *       held back is published then, and the next reading of the outbox takes it.</li>
 * </ol>
 *
 * <p>Each step takes its batches, organizations or files one at a time (ADR 138): one that fails with an error of its
 * own is logged and left for the next exchange, and the step goes on with the next one.
 */
@Service
public class BankExchange {

    private static final Logger log = LoggerFactory.getLogger(BankExchange.class);
    /** The unique index that lets one copy of a bank's message be applied. */
    static final String ONE_APPLIED = "bank_files_one_applied";

    private final BatchRepository batches;
    private final PayoutRepository payouts;
    private final BankFileRepository files;
    private final PayoutAnswerService answers;
    private final PayoutBank bank;
    private final PayoutsMetrics metrics;
    private final PayoutEvents events;
    private final PayoutsProperties properties;
    private final ObservationRegistry observations;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public BankExchange(
            BatchRepository batches,
            PayoutRepository payouts,
            BankFileRepository files,
            PayoutAnswerService answers,
            PayoutBank bank,
            PayoutsMetrics metrics,
            PayoutEvents events,
            PayoutsProperties properties,
            ObservationRegistry observations,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.batches = batches;
        this.payouts = payouts;
        this.files = files;
        this.answers = answers;
        this.bank = bank;
        this.metrics = metrics;
        this.events = events;
        this.properties = properties;
        this.observations = observations;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * Step 1: sends every batch the bank has not acknowledged yet, those never tried first. A batch whose sending fails
     * with an error of its own is recorded as an attempt like one the bank refused, so it goes behind the others.
     */
    public void send(int limit) {
        for (Batch batch : batches.unsent(limit)) {
            try {
                Observation.createNotStarted("ledger.payouts.batch.send", observations)
                        .contextualName("send payout batch")
                        .observe(() -> sendOne(batch));
            } catch (RuntimeException failed) {
                log.error(
                        "Batch {} of organization {} could not be sent: {}",
                        batch.number(),
                        batch.organizationId(),
                        failed.toString());
                transactions.executeWithoutResult(
                        status -> batches.attempted(batch.id(), "failed: the worker could not send the file", now()));
                metrics.fileSent("failed", batch.sendAttempts() + 1);
            }
        }
    }

    private void sendOne(Batch batch) {
        byte[] content = transactions.execute(
                status -> batches.file(batch.organizationId(), batch.id()).orElseThrow());
        Upload upload = bank.upload(
                batch.participantId(),
                new PayoutBank.BatchFile(batch.messageId(), batch.fileName(), batch.fileType(), content));
        int attempt = batch.sendAttempts() + 1;
        if (upload.result() == Upload.Result.ACKNOWLEDGED) {
            transactions.executeWithoutResult(status -> {
                Batch locked = batches.lock(batch.id()).orElseThrow();
                if (locked.status() != com.iamcesarcuellar.ledger.payouts.BatchStatus.CLOSED) {
                    return;
                }
                List<Payout> inBatch = payouts.ofBatch(batch.id(), true);
                Instant now = after(locked.closedAt());
                batches.sent(batch.id(), upload.fileId(), now);
                payouts.sent(batch.id(), now);
                for (Payout payout : inBatch) {
                    if (payout.status() == PayoutStatus.BATCHED) {
                        events.changed(
                                payout, PayoutStatus.SENT, payout.batchId(), payout.batchPosition(), null, null, null);
                        metrics.step(PayoutStatus.SENT, null);
                    }
                }
            });
            metrics.fileSent("acknowledged", attempt);
            log.info(
                    "Batch {} of organization {} sent to the bank as file {}",
                    batch.number(),
                    batch.organizationId(),
                    upload.fileId());
            return;
        }
        transactions.executeWithoutResult(status -> batches.attempted(
                batch.id(), upload.result().name().toLowerCase(Locale.ROOT) + ": " + upload.detail(), now()));
        metrics.fileSent(upload.result() == Upload.Result.REFUSED ? "refused" : "no_answer", attempt);
        if (upload.result() == Upload.Result.REFUSED) {
            log.error(
                    "The bank refused the file of batch {} of organization {}: {}",
                    batch.number(),
                    batch.organizationId(),
                    upload.detail());
        }
    }

    /** Step 2: takes from each organization's outbox the files after its cursor. */
    public void take(int limit) {
        for (Cursor cursor : files.cursors()) {
            try {
                Observation.createNotStarted("ledger.payouts.bank.take", observations)
                        .contextualName("take bank files")
                        .observe(() -> takeFor(cursor, limit));
            } catch (RuntimeException failed) {
                log.error(
                        "The bank's outbox of organization {} could not be read this time: {}",
                        cursor.organizationId(),
                        failed.toString());
            }
        }
    }

    private void takeFor(Cursor cursor, int limit) {
        List<PublishedFile> published = bank.outbox(cursor.participantId(), cursor.lastSequence(), limit);
        if (published == null) {
            return;
        }
        if (published.isEmpty()) {
            transactions.executeWithoutResult(status -> files.polled(cursor.organizationId(), now()));
            return;
        }
        for (PublishedFile file : published) {
            byte[] content = bank.download(cursor.participantId(), file.fileId());
            if (content == null) {
                return;
            }
            byte[] digest = BatchService.sha256(content);
            if (!HexFormat.of().formatHex(digest).equalsIgnoreCase(file.sha256())) {
                log.error("The bank's file {} does not match its SHA-256; it is taken again later", file.fileId());
                return;
            }
            transactions.executeWithoutResult(status -> {
                Cursor locked = files.lockCursor(cursor.organizationId()).orElseThrow();
                if (file.sequence() <= locked.lastSequence()) {
                    return;
                }
                Instant now = now();
                files.insert(
                        new BankFile(
                                Ids.newId(now),
                                cursor.organizationId(),
                                file.fileId(),
                                file.sequence(),
                                file.type(),
                                file.messageId(),
                                digest,
                                now,
                                "received",
                                null),
                        content);
                files.advance(cursor.organizationId(), file.sequence(), now);
            });
        }
    }

    /** Step 3: applies the files taken, in the order the bank published them, then marks the batches answered whole. */
    public void apply(int limit) {
        Set<java.util.UUID> organizations = new HashSet<>();
        for (BankFile file : files.pending(limit)) {
            organizations.add(file.organizationId());
            try {
                Observation.createNotStarted("ledger.payouts.bank.apply", observations)
                        .contextualName("apply bank file")
                        .lowCardinalityKeyValue("file.type", file.fileType())
                        .observe(() -> applyOne(file));
            } catch (RuntimeException failed) {
                log.error(
                        "The bank's file {} could not be applied this time: {}", file.bankFileId(), failed.toString());
            }
        }
        for (java.util.UUID organizationId : organizations) {
            for (java.util.UUID batchId : batches.sentOf(organizationId)) {
                transactions.executeWithoutResult(status -> {
                    Batch locked = batches.lock(batchId).orElseThrow();
                    if (locked.status() == com.iamcesarcuellar.ledger.payouts.BatchStatus.SENT
                            && payouts.unansweredIn(batchId) == 0) {
                        batches.answered(batchId, after(locked.sentAt()));
                    }
                });
            }
        }
    }

    private void applyOne(BankFile file) {
        byte[] content = transactions.execute(status -> files.content(file.id()));
        BankAnswers read = bank.read(file.fileType(), content);
        if (read == null) {
            log.error("The bank's file {} could not be read; it is kept as unreadable", file.bankFileId());
            transactions.executeWithoutResult(status -> files.finish(file.id(), "unreadable", now()));
            metrics.fileTaken(file.fileType(), "unreadable");
            return;
        }
        Boolean repeated =
                transactions.execute(status -> files.appliedMessage(file.organizationId(), file.messageId()));
        if (Boolean.TRUE.equals(repeated)) {
            transactions.executeWithoutResult(status -> files.finish(file.id(), "repeated", now()));
            metrics.fileTaken(file.fileType(), "repeated");
            log.info(
                    "The bank's file {} repeats message {}, applied already: no effect",
                    file.bankFileId(),
                    file.messageId());
            return;
        }
        Set<Integer> done = new HashSet<>(transactions.execute(status -> files.recordedPositions(file.id())));
        boolean deferred = false;
        for (TransactionAnswer answer : read.transactions()) {
            if (done.contains(answer.position())) {
                continue;
            }
            try {
                if (answers.apply(file, read.messageId(), answer) == PayoutAnswerService.Outcome.DEFERRED) {
                    deferred = true;
                }
            } catch (RuntimeException failed) {
                deferred = true;
                log.warn(
                        "Transaction {} of the bank's file {} was not applied, and is tried again: {}",
                        answer.position(),
                        file.bankFileId(),
                        failed.getMessage());
            }
        }
        if (deferred) {
            return;
        }
        try {
            transactions.executeWithoutResult(status -> files.finish(file.id(), "applied", now()));
            metrics.fileTaken(file.fileType(), "applied");
        } catch (DataIntegrityViolationException refused) {
            // A copy of the same message was applied meanwhile; any other refusal is not this case, and the step logs
            // the file as one that failed with an error of its own (ADR 138, 206).
            if (!DatabaseRefusals.by(refused, ONE_APPLIED)) {
                throw refused;
            }
            transactions.executeWithoutResult(status -> files.finish(file.id(), "repeated", now()));
            metrics.fileTaken(file.fileType(), "repeated");
        }
    }

    /** Step 4: asks the bank about the batches sent a while ago that it has not answered whole. */
    public void ask(int limit) {
        Instant now = clock.instant();
        for (Batch batch :
                batches.unanswered(now.minus(properties.statusWait()), now.minus(properties.statusInterval()), limit)) {
            try {
                BatchState state = bank.batchState(batch.participantId(), batch.messageId());
                metrics.statusQueried(state.state().name().toLowerCase(Locale.ROOT), state.recovered());
                transactions.executeWithoutResult(status -> batches.queried(batch.id(), now()));
                if (state.recovered()) {
                    log.info(
                            "The bank published the report of batch {} of organization {} when asked",
                            batch.number(),
                            batch.organizationId());
                }
            } catch (RuntimeException failed) {
                log.error(
                        "The bank could not be asked about batch {} of organization {} this time: {}",
                        batch.number(),
                        batch.organizationId(),
                        failed.toString());
            }
        }
    }

    /** What waits, for the gauges. */
    public void measure() {
        BatchRepository.Backlog backlog = batches.backlog();
        PayoutRepository.Positions positions = payouts.positions();
        metrics.measured(
                backlog.unsent(),
                backlog.unanswered(),
                files.waitingCount(),
                positions.inTransitAmount(),
                positions.toReturnAmount(),
                positions.toReturnCount());
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    private Instant after(Instant earlier) {
        Instant now = now();
        return earlier != null && now.isBefore(earlier) ? earlier : now;
    }
}
