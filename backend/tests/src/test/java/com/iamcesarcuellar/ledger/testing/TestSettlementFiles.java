package com.iamcesarcuellar.ledger.testing;

import com.iamcesarcuellar.ledger.reconciliation.rail.SettlementFiles;
import com.iamcesarcuellar.ledger.simulator.messages.StatementMessages;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The rail's mailbox of settlement files as reconciliation's port sees it, in the tests (ADR 130). A test writes a
 * participant's file with the simulator's own writer (camt.053), with whatever lines and differences it chooses, and
 * publishes it here; the ledger reads the mailbox, downloads the file and reads it with its real adapter, as it does with
 * the simulated rail. A read of the mailbox may be scripted to get no answer.
 */
public final class TestSettlementFiles implements SettlementFiles {

    private record Stored(MailboxEntry entry, byte[] content) {}

    private final SettlementFiles real;
    private final Clock clock;
    private final Map<String, List<Stored>> mailboxes = new ConcurrentHashMap<>();
    private final Map<String, Deque<Boolean>> silent = new ConcurrentHashMap<>();

    TestSettlementFiles(SettlementFiles real, Clock clock) {
        this.real = real;
        this.clock = clock;
    }

    @Override
    public List<MailboxEntry> mailbox(String participantId, long after, int limit) {
        Deque<Boolean> scripted = silent.get(participantId);
        if (scripted != null) {
            synchronized (scripted) {
                if (Boolean.TRUE.equals(scripted.pollFirst())) {
                    return null;
                }
            }
        }
        List<Stored> files = mailboxes.getOrDefault(participantId, List.of());
        synchronized (files) {
            return files.stream()
                    .map(Stored::entry)
                    .filter(entry -> entry.sequence() > after)
                    .limit(limit)
                    .toList();
        }
    }

    @Override
    public byte[] download(String participantId, String fileId) {
        List<Stored> files = mailboxes.getOrDefault(participantId, List.of());
        synchronized (files) {
            return files.stream()
                    .filter(stored -> stored.entry().fileId().equals(fileId))
                    .map(Stored::content)
                    .findFirst()
                    .orElse(null);
        }
    }

    @Override
    public Statement read(byte[] content) {
        return real.read(content);
    }

    /** Writes the participant's file with the simulator's writer and puts it in its mailbox; answers the file's id. */
    public String publish(StatementMessages.Header header, List<StatementMessages.Line> lines) {
        return put(header.participantId(), header.messageId(), StatementMessages.statement(header, lines));
    }

    /** Puts these bytes in the participant's mailbox as they are (a copy, a conflict, a file that is not one). */
    public String put(String participantId, String messageId, byte[] content) {
        List<Stored> files = mailboxes.computeIfAbsent(participantId, id -> new ArrayList<>());
        synchronized (files) {
            String fileId = "SF" + UUID.randomUUID().toString().replace("-", "");
            files.add(new Stored(
                    new MailboxEntry(files.size() + 1L, fileId, messageId, TestBank.sha256(content), clock.instant()),
                    content));
            return fileId;
        }
    }

    /** The next read of the participant's mailbox gets no answer. */
    public void silenceNextRead(String participantId) {
        silent.computeIfAbsent(participantId, id -> new ArrayDeque<>()).add(Boolean.TRUE);
    }
}
