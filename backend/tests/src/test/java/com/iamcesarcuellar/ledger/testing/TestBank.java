package com.iamcesarcuellar.ledger.testing;

import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank;
import com.iamcesarcuellar.ledger.simulator.bank.BankMessages;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The bank as the ledger's port sees it, in the tests (ADR 130). The batch's file is built and the bank's files are read by
 * the ledger's real adapter, so their bytes are the ones the simulated bank exchanges; what goes over the network (the
 * directory, uploads, the bank's outbox, downloads and the status of a batch) is answered here, in memory. A test
 * decides how the bank answers each batch, with the simulator's own writer of the bank's files (pain.002, camt.054), and
 * may script the next upload of a participant (refused, silent, or kept with its answer lost) and the next reading of
 * its outbox (silent); either call may also fail with an error of its own, as a defect of the adapter would.
 */
public final class TestBank implements PayoutBank {

    /** How the bank answers the next call of a kind. */
    public enum Script {
        ANSWER,
        REFUSE,
        NO_ANSWER,
        LOST_ANSWER,
        FAIL
    }

    /** A file the bank received from a participant, as the bank read it. */
    public record Uploaded(String participantId, String fileId, BatchFile file, BankMessages.Batch batch) {}

    private record Published(PublishedFile file, byte[] content) {}

    private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");

    private final PayoutBank real;
    private final Clock clock;
    private final Map<String, Uploaded> uploads = new ConcurrentHashMap<>();
    private final Map<String, List<Published>> outboxes = new ConcurrentHashMap<>();
    private final Map<String, String> answered = new ConcurrentHashMap<>();
    private final Map<String, Deque<Script>> uploadScripts = new ConcurrentHashMap<>();
    private final Map<String, Deque<Script>> readScripts = new ConcurrentHashMap<>();

    TestBank(PayoutBank real, Clock clock) {
        this.real = real;
        this.clock = clock;
    }

    @Override
    public List<DestinationBank> directory(String participantId) {
        return List.of(
                new DestinationBank("9001", "Banco Simulado Uno"),
                new DestinationBank("9002", "Banco Simulado Dos"),
                new DestinationBank("9003", "Cooperativa Simulada Tres"));
    }

    @Override
    public BatchFile batchFile(BatchToPay batch) {
        return real.batchFile(batch);
    }

    @Override
    public Upload upload(String participantId, BatchFile file) {
        Script script = next(uploadScripts, participantId);
        if (script == Script.FAIL) {
            throw new IllegalStateException("failure (test)");
        }
        if (script == Script.NO_ANSWER) {
            return new Upload(Upload.Result.NO_ANSWER, null, "no answer (test)");
        }
        if (script == Script.REFUSE) {
            return new Upload(Upload.Result.REFUSED, null, "refused (test)");
        }
        Uploaded existing = uploads.get(file.messageId());
        if (existing != null) {
            if (!java.util.Arrays.equals(existing.file().content(), file.content())) {
                return new Upload(Upload.Result.REFUSED, null, "another file with the same message");
            }
        } else {
            BankMessages.Batch read = BankMessages.readBatch(file.content());
            existing = new Uploaded(
                    participantId, "BF" + UUID.randomUUID().toString().replace("-", ""), file, read);
            uploads.put(file.messageId(), existing);
        }
        return script == Script.LOST_ANSWER
                ? new Upload(Upload.Result.NO_ANSWER, null, "answer lost (test)")
                : new Upload(Upload.Result.ACKNOWLEDGED, existing.fileId(), null);
    }

    @Override
    public List<PublishedFile> outbox(String participantId, long after, int limit) {
        Script script = next(readScripts, participantId);
        if (script == Script.FAIL) {
            throw new IllegalStateException("failure (test)");
        }
        if (script == Script.NO_ANSWER) {
            return null;
        }
        List<Published> files = outboxes.getOrDefault(participantId, List.of());
        synchronized (files) {
            return files.stream()
                    .map(Published::file)
                    .filter(file -> file.sequence() > after)
                    .limit(limit)
                    .toList();
        }
    }

    @Override
    public byte[] download(String participantId, String fileId) {
        List<Published> files = outboxes.getOrDefault(participantId, List.of());
        synchronized (files) {
            return files.stream()
                    .filter(file -> file.file().fileId().equals(fileId))
                    .map(Published::content)
                    .findFirst()
                    .orElse(null);
        }
    }

    @Override
    public BankAnswers read(String fileType, byte[] content) {
        return real.read(fileType, content);
    }

    @Override
    public BatchState batchState(String participantId, String messageId) {
        Uploaded uploaded = uploads.get(messageId);
        if (uploaded == null || !uploaded.participantId().equals(participantId)) {
            return new BatchState(BatchState.State.UNKNOWN, false);
        }
        return new BatchState(
                answered.containsKey(messageId) ? BatchState.State.ANSWERED : BatchState.State.PENDING, false);
    }

    /** What the participant uploaded, oldest first. */
    public List<Uploaded> uploadsOf(String participantId) {
        return uploads.values().stream()
                .filter(uploaded -> uploaded.participantId().equals(participantId))
                .sorted(java.util.Comparator.comparing(
                        uploaded -> uploaded.file().messageId()))
                .toList();
    }

    /** The uploaded batch of that message. */
    public Uploaded upload(String messageId) {
        return uploads.get(messageId);
    }

    /** What the participant uploaded that the bank has not answered yet, oldest first. */
    public List<Uploaded> unanswered(String participantId) {
        return uploadsOf(participantId).stream()
                .filter(uploaded -> !answered.containsKey(uploaded.file().messageId()))
                .toList();
    }

    /**
     * The bank's close for the participant: every batch it has not answered is answered, each payout paid unless its
     * identifier has a reason in {@code rejected}. Answers how many batches it answered.
     */
    public int close(String participantId, Map<UUID, String> rejected) {
        int closed = 0;
        for (Uploaded uploaded : unanswered(participantId)) {
            Map<String, String> byEndToEnd = new java.util.HashMap<>();
            rejected.forEach(
                    (payout, reason) -> byEndToEnd.put(payout.toString().replace("-", ""), reason));
            report(uploaded.file().messageId(), byEndToEnd);
            closed++;
        }
        return closed;
    }

    /** The transaction of a payout in the batches the participant uploaded, if any. */
    public java.util.Optional<BankMessages.Transaction> transactionOf(String participantId, UUID payoutId) {
        String endToEnd = payoutId.toString().replace("-", "");
        return uploadsOf(participantId).stream()
                .flatMap(uploaded -> uploaded.batch().transactions().stream())
                .filter(transaction -> transaction.endToEndId().equals(endToEnd))
                .findFirst();
    }

    /**
     * Publishes the status report of a batch: each transaction paid, unless its end-to-end identifier has a reason in
     * {@code rejected}. Publishing it again publishes a second copy, as a repeated report of the bank does.
     */
    public String report(String messageId, Map<String, String> rejected) {
        Uploaded uploaded = uploads.get(messageId);
        if (uploaded == null) {
            throw new IllegalStateException("The bank has no batch " + messageId);
        }
        List<BankMessages.Decision> decisions = new ArrayList<>();
        for (BankMessages.Transaction transaction : uploaded.batch().transactions()) {
            String reason = rejected.get(transaction.endToEndId());
            decisions.add(new BankMessages.Decision(
                    transaction.instructionId(),
                    transaction.endToEndId(),
                    reason == null,
                    reason,
                    transaction.amount()));
        }
        String reportId = "RPT" + UUID.randomUUID().toString().replace("-", "").substring(0, 28);
        byte[] content = BankMessages.statusReport(
                reportId,
                clock.instant(),
                messageId,
                uploaded.batch().paymentInfoId(),
                uploaded.batch().declaredCount(),
                uploaded.batch().declaredSum(),
                decisions);
        answered.put(messageId, reportId);
        return publish(uploaded.participantId(), BankMessages.PAIN_002, reportId, content);
    }

    /** Publishes a status report of part of a batch: only the transactions of these end-to-end identifiers, paid. */
    public String reportPart(String messageId, java.util.Set<String> endToEndIds) {
        Uploaded uploaded = uploads.get(messageId);
        List<BankMessages.Decision> decisions = new ArrayList<>();
        long sum = 0;
        for (BankMessages.Transaction transaction : uploaded.batch().transactions()) {
            if (endToEndIds.contains(transaction.endToEndId())) {
                decisions.add(new BankMessages.Decision(
                        transaction.instructionId(), transaction.endToEndId(), true, null, transaction.amount()));
                sum += transaction.amount();
            }
        }
        String reportId = "RPT" + UUID.randomUUID().toString().replace("-", "").substring(0, 28);
        byte[] content = BankMessages.statusReport(
                reportId,
                clock.instant(),
                messageId,
                uploaded.batch().paymentInfoId(),
                decisions.size(),
                sum,
                decisions);
        return publish(uploaded.participantId(), BankMessages.PAIN_002, reportId, content);
    }

    /** Publishes the bank's notice that paid transactions of the participant came back, with their reason. */
    public String returnPaid(String participantId, List<BankMessages.Returned> returned) {
        String noticeId = "RTN" + UUID.randomUUID().toString().replace("-", "").substring(0, 28);
        byte[] content = BankMessages.returnNotice(
                noticeId, clock.instant(), "0000000001", LocalDate.ofInstant(clock.instant(), COLOMBIA), returned);
        return publish(participantId, BankMessages.CAMT_054, noticeId, content);
    }

    /** Scripts the next uploads of the participant, in order. */
    public void nextUploads(String participantId, Script... scripts) {
        uploadScripts.computeIfAbsent(participantId, id -> new ArrayDeque<>()).addAll(List.of(scripts));
    }

    /** Scripts the next reads of the participant's outbox, in order. */
    public void nextReads(String participantId, Script... scripts) {
        readScripts.computeIfAbsent(participantId, id -> new ArrayDeque<>()).addAll(List.of(scripts));
    }

    private String publish(String participantId, String type, String messageId, byte[] content) {
        List<Published> files = outboxes.computeIfAbsent(participantId, id -> new ArrayList<>());
        synchronized (files) {
            String fileId = "BO" + UUID.randomUUID().toString().replace("-", "");
            Instant now = clock.instant();
            files.add(new Published(
                    new PublishedFile(fileId, files.size() + 1L, type, messageId, sha256(content), now), content));
            return fileId;
        }
    }

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static Script next(Map<String, Deque<Script>> scripts, String participantId) {
        Deque<Script> queue = scripts.get(participantId);
        if (queue == null) {
            return Script.ANSWER;
        }
        synchronized (queue) {
            Script script = queue.pollFirst();
            return script == null ? Script.ANSWER : script;
        }
    }
}
