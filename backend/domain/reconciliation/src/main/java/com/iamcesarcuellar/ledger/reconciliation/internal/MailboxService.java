package com.iamcesarcuellar.ledger.reconciliation.internal;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.payments.RailParticipants;
import com.iamcesarcuellar.ledger.reconciliation.ReconciliationProblems;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationConfiguration.ReconciliationProperties;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationParticipantRepository.Participant;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.FileLine;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.Receipt;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.SettlementFile;
import com.iamcesarcuellar.ledger.reconciliation.rail.SettlementFiles;
import com.iamcesarcuellar.ledger.reconciliation.rail.SettlementFiles.Line;
import com.iamcesarcuellar.ledger.reconciliation.rail.SettlementFiles.MailboxEntry;
import com.iamcesarcuellar.ledger.reconciliation.rail.SettlementFiles.Statement;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Takes each organization's settlement files from the rail's mailbox (ADR 90), outside any transaction while the rail is
 * asked and in a short transaction of its own around each file, with the organization's reconciliation row locked:
 *
 * <ul>
 *   <li>each entry after the cursor is downloaded and checked against its SHA-256; the cursor moves past it in the
 *       transaction that records what it was, so a file is taken once however many reads run at once;</li>
 *   <li>a message already kept with the same content is a repetition: recorded, counted, and it changes nothing; the
 *       same message, or the same number, with other content is a conflict: recorded and refused;</li>
 *   <li>a new file is kept once, whole, with its lines, and validated whole before anything is applied (ADR 90): it is
 *       the organization's participant's and in COP, its count, its sums and its closing balance agree with its lines,
 *       its number follows the one before and it opens at that one's closing balance. One that does not add up is kept
 *       rejected with the reason and never applied; one that arrives before the one it follows waits for it.</li>
 * </ul>
 *
 * The worker reads every enrolled organization's mailbox every so often; the API reads one at once when asked.
 */
@Service
public class MailboxService {

    private static final Logger log = LoggerFactory.getLogger(MailboxService.class);

    /** What one read of an organization's mailbox did. */
    public record Poll(
            int entries, int stored, int repeated, int conflicts, int rejected, long lastSequence, boolean answered) {}

    private final ReconciliationParticipantRepository participants;
    private final SettlementFileRepository files;
    private final SettlementFiles rail;
    private final RailParticipants railParticipants;
    private final ClearingAccounts accounts;
    private final ReconciliationEvents events;
    private final ReconciliationMetrics metrics;
    private final ReconciliationProperties properties;
    private final ObservationRegistry observations;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public MailboxService(
            ReconciliationParticipantRepository participants,
            SettlementFileRepository files,
            SettlementFiles rail,
            RailParticipants railParticipants,
            ClearingAccounts accounts,
            ReconciliationEvents events,
            ReconciliationMetrics metrics,
            ReconciliationProperties properties,
            ObservationRegistry observations,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.participants = participants;
        this.files = files;
        this.rail = rail;
        this.railParticipants = railParticipants;
        this.accounts = accounts;
        this.events = events;
        this.metrics = metrics;
        this.properties = properties;
        this.observations = observations;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * Reads the mailbox of every organization enrolled in the rail. Answers how many could not be read this time,
     * because the rail did not answer or the reading failed; the next run reads them again.
     */
    public int pollAll() {
        int unread = 0;
        for (Map.Entry<UUID, String> enrolled : railParticipants.enrolled().entrySet()) {
            try {
                if (!poll(enrolled.getKey(), enrolled.getValue()).answered()) {
                    unread++;
                }
            } catch (RuntimeException failed) {
                unread++;
                log.warn(
                        "The mailbox of organization {} could not be read this time: {}",
                        enrolled.getKey(),
                        failed.getMessage());
            }
        }
        return unread;
    }

    /** Reads the organization's mailbox now; 409 not-a-rail-participant when it is no participant of the rail yet. */
    public Poll pollNow(UUID organizationId) {
        String participantId =
                railParticipants.participantOf(organizationId).orElseThrow(ReconciliationProblems::notARailParticipant);
        return poll(organizationId, participantId);
    }

    private Poll poll(UUID organizationId, String participantId) {
        return Observation.createNotStarted("ledger.reconciliation.mailbox.read", observations)
                .contextualName("read the rail's mailbox")
                .observe(() -> read(organizationId, participantId));
    }

    private Poll read(UUID organizationId, String participantId) {
        Participant participant = ensure(organizationId, participantId);
        List<MailboxEntry> entries = rail.mailbox(participantId, participant.lastSequence(), properties.mailboxLimit());
        if (entries == null) {
            return new Poll(0, 0, 0, 0, 0, participant.lastSequence(), false);
        }
        if (entries.isEmpty()) {
            transactions.executeWithoutResult(status -> participants.polled(organizationId, now()));
            return new Poll(0, 0, 0, 0, 0, participant.lastSequence(), true);
        }
        int stored = 0;
        int repeated = 0;
        int conflicts = 0;
        int rejected = 0;
        long last = participant.lastSequence();
        for (MailboxEntry entry : entries) {
            byte[] content = rail.download(participantId, entry.fileId());
            if (content == null) {
                break;
            }
            byte[] digest = sha256(content);
            if (!HexFormat.of().formatHex(digest).equalsIgnoreCase(entry.sha256())) {
                log.error(
                        "The rail's settlement file {} does not match its SHA-256; it is taken again later",
                        entry.fileId());
                break;
            }
            Statement statement = rail.read(content);
            String outcome = transactions.execute(
                    status -> take(organizationId, participantId, entry, content, digest, statement));
            switch (outcome == null ? "skipped" : outcome) {
                case "stored" -> stored++;
                case "rejected" -> {
                    stored++;
                    rejected++;
                }
                case "repeated" -> repeated++;
                case "conflict" -> conflicts++;
                default -> {
                    // Another read took this entry meanwhile.
                }
            }
            last = Math.max(last, entry.sequence());
        }
        return new Poll(entries.size(), stored, repeated, conflicts, rejected, last, true);
    }

    private Participant ensure(UUID organizationId, String participantId) {
        Optional<Participant> known = participants.find(organizationId);
        if (known.isPresent()) {
            return known.get();
        }
        UUID clearing = accounts.clearing(organizationId)
                .orElseThrow(() ->
                        new IllegalStateException("Organization " + organizationId + " has no rail clearing account"));
        transactions.executeWithoutResult(
                status -> participants.ensure(organizationId, participantId, clearing, now()));
        return participants.find(organizationId).orElseThrow();
    }

    /** One entry of the mailbox, in its own transaction with the organization's row locked: what it was, and the cursor past it. */
    private String take(
            UUID organizationId,
            String participantId,
            MailboxEntry entry,
            byte[] content,
            byte[] digest,
            Statement statement) {
        Participant participant = participants.lock(organizationId).orElseThrow();
        if (entry.sequence() <= participant.lastSequence()) {
            return null;
        }
        Instant now = now();
        String messageId = statement == null ? entry.messageId() : statement.messageId();
        Optional<SettlementFile> sameMessage = files.byMessage(organizationId, messageId);
        Optional<SettlementFile> sameNumber =
                statement == null ? Optional.empty() : files.bySequence(organizationId, statement.sequence());
        String outcome;
        UUID fileId = null;
        String detail = null;
        if (sameMessage.isPresent() && MessageDigest.isEqual(sameMessage.get().sha256(), digest)) {
            outcome = "repeated";
            fileId = sameMessage.get().id();
            detail = "The same message with the same content: no effect.";
            log.info(
                    "Settlement file {} of organization {} arrived again with the same content: no effect",
                    messageId,
                    organizationId);
        } else if (sameMessage.isPresent() || sameNumber.isPresent()) {
            outcome = "conflict";
            detail = sameMessage.isPresent()
                    ? "The same message with other content: refused."
                    : "File number " + statement.sequence() + " was kept already with other content: refused.";
            log.error(
                    "Settlement file {} of organization {} conflicts with one kept already: {}",
                    messageId,
                    organizationId,
                    detail);
        } else {
            SettlementFile kept = keep(
                    organizationId,
                    participantId,
                    entry,
                    content,
                    digest,
                    statement,
                    now,
                    participant.clearingAccount());
            fileId = kept.id();
            outcome = SettlementFileRepository.REJECTED.equals(kept.status()) ? "rejected" : "stored";
        }
        files.insertReceipt(new Receipt(
                Ids.newId(now),
                organizationId,
                entry.sequence(),
                entry.fileId(),
                messageId,
                digest,
                "rejected".equals(outcome) ? "stored" : outcome,
                fileId,
                detail,
                now));
        participants.advance(organizationId, entry.sequence(), now);
        metrics.fileTaken(outcome);
        return outcome;
    }

    /** Keeps a new file whole with its lines, validated before anything is applied; then what waited for it. */
    private SettlementFile keep(
            UUID organizationId,
            String participantId,
            MailboxEntry entry,
            byte[] content,
            byte[] digest,
            Statement statement,
            Instant now,
            UUID clearing) {
        UUID id = Ids.newId(now);
        String reason = statement == null
                ? "The file is not a camt.053.001.08 settlement file this ledger reads."
                : selfCheck(participantId, statement);
        String status;
        if (reason != null) {
            status = SettlementFileRepository.REJECTED;
        } else {
            Continuity continuity = continuity(organizationId, statement);
            status = continuity.status();
            reason = continuity.reason();
        }
        SettlementFile file = new SettlementFile(
                id,
                organizationId,
                entry.fileId(),
                statement == null ? entry.messageId() : statement.messageId(),
                statement == null ? null : statement.sequence(),
                statement == null ? null : statement.settlementDate(),
                statement == null ? null : statement.periodFrom(),
                statement == null ? null : statement.periodTo(),
                statement == null ? null : statement.currency(),
                statement == null ? null : statement.openingBalance(),
                statement == null ? null : statement.closingBalance(),
                statement == null ? null : statement.lines().size(),
                statement == null ? null : count(statement, "credit"),
                statement == null ? null : sum(statement, "credit"),
                statement == null ? null : count(statement, "debit"),
                statement == null ? null : sum(statement, "debit"),
                digest,
                content.length,
                truncated(now),
                status,
                reason,
                SettlementFileRepository.VALIDATED.equals(status) ? now : null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
        files.insert(file, content);
        if (statement != null) {
            for (Line line : statement.lines()) {
                files.insertLine(
                        organizationId,
                        new FileLine(
                                id,
                                line.number(),
                                line.direction(),
                                line.amount(),
                                line.kind(),
                                line.reference(),
                                line.endToEndId(),
                                line.originalTransactionId(),
                                line.settlementDate(),
                                line.bookedAt()));
            }
        }
        if (SettlementFileRepository.REJECTED.equals(status)) {
            events.rejected(clearing, file, reason);
            log.error(
                    "Settlement file {} of organization {} is kept rejected: {}",
                    file.messageId(),
                    organizationId,
                    reason);
            return file;
        }
        events.received(clearing, file);
        log.info(
                "Settlement file {} number {} of organization {} kept: {}",
                file.messageId(),
                file.sequence(),
                organizationId,
                status);
        if (SettlementFileRepository.VALIDATED.equals(status)) {
            releaseWaiting(organizationId, clearing, now);
        }
        return file;
    }

    /** The files that waited for the one before them, validated in order now that it is here, or rejected. */
    private void releaseWaiting(UUID organizationId, UUID clearing, Instant now) {
        for (SettlementFile waiting : files.waitingPrevious(organizationId)) {
            Optional<SettlementFile> previous = files.bySequence(organizationId, waiting.sequence() - 1);
            if (previous.isEmpty()
                    || SettlementFileRepository.WAITING_PREVIOUS.equals(
                            previous.get().status())) {
                return;
            }
            if (!waiting.openingBalance().equals(previous.get().closingBalance())) {
                String reason = "It opens at " + waiting.openingBalance() + " but file "
                        + previous.get().sequence() + " closed at "
                        + previous.get().closingBalance() + ".";
                files.rejected(waiting.id(), reason);
                events.rejected(clearing, waiting, reason);
                metrics.fileTaken("rejected");
                return;
            }
            files.validated(waiting.id(), now);
            log.info(
                    "Settlement file {} number {} of organization {} no longer waits for the one before it",
                    waiting.messageId(),
                    waiting.sequence(),
                    organizationId);
        }
    }

    /** Why the file does not add up on its own, or null when it does. */
    static String selfCheck(String participantId, Statement statement) {
        if (!participantId.equals(statement.participantId())) {
            return "The file tells the position of participant " + statement.participantId()
                    + ", not of this organization's.";
        }
        if (!"COP".equals(statement.currency()) || !statement.allInCurrency()) {
            return "The file is not in COP.";
        }
        if (statement.sequence() < 1) {
            return "The file's number is not 1 or more.";
        }
        if (!statement.periodTo().isAfter(statement.periodFrom())) {
            return "The file's period ends before it starts.";
        }
        int credits = count(statement, "credit");
        int debits = count(statement, "debit");
        long creditSum = sum(statement, "credit");
        long debitSum = sum(statement, "debit");
        if (statement.statedEntries() != statement.lines().size()
                || statement.statedCredits() != credits
                || statement.statedDebits() != debits) {
            return "The file says it has " + statement.statedEntries() + " lines (" + statement.statedCredits()
                    + " credits, "
                    + statement.statedDebits() + " debits) and has "
                    + statement.lines().size() + " (" + credits + ", " + debits
                    + ").";
        }
        if (statement.statedCreditSum() != creditSum || statement.statedDebitSum() != debitSum) {
            return "The file's sums (" + statement.statedCreditSum() + " credited, " + statement.statedDebitSum()
                    + " debited) are not those of its lines (" + creditSum + ", " + debitSum + ").";
        }
        if (statement.closingBalance() != statement.openingBalance() + creditSum - debitSum) {
            return "The file closes at " + statement.closingBalance()
                    + ", not at its opening plus its credits minus its " + "debits ("
                    + (statement.openingBalance() + creditSum - debitSum) + ").";
        }
        return null;
    }

    private record Continuity(String status, String reason) {}

    /** Whether the file follows the one before it: validated, waiting for it, or rejected. */
    private Continuity continuity(UUID organizationId, Statement statement) {
        if (statement.sequence() == 1) {
            return statement.openingBalance() == 0
                    ? new Continuity(SettlementFileRepository.VALIDATED, null)
                    : new Continuity(
                            SettlementFileRepository.REJECTED,
                            "The first file opens at " + statement.openingBalance() + ", not at zero.");
        }
        Optional<SettlementFile> previous = files.bySequence(organizationId, statement.sequence() - 1);
        if (previous.isEmpty()
                || SettlementFileRepository.WAITING_PREVIOUS.equals(
                        previous.get().status())) {
            return new Continuity(SettlementFileRepository.WAITING_PREVIOUS, null);
        }
        if (previous.get().closingBalance() != statement.openingBalance()) {
            return new Continuity(
                    SettlementFileRepository.REJECTED,
                    "It opens at " + statement.openingBalance() + " but file "
                            + previous.get().sequence() + " closed at "
                            + previous.get().closingBalance() + ".");
        }
        return new Continuity(SettlementFileRepository.VALIDATED, null);
    }

    private static int count(Statement statement, String direction) {
        return (int) statement.lines().stream()
                .filter(line -> direction.equals(line.direction()))
                .count();
    }

    private static long sum(Statement statement, String direction) {
        return statement.lines().stream()
                .filter(line -> direction.equals(line.direction()))
                .mapToLong(Line::amount)
                .sum();
    }

    static byte[] sha256(byte[] content) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(content);
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    private static Instant truncated(Instant instant) {
        return instant.truncatedTo(ChronoUnit.MILLIS);
    }
}
