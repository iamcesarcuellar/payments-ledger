package com.iamcesarcuellar.ledger.testing;

import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import com.iamcesarcuellar.ledger.payments.rail.InstantPaymentRail;
import com.iamcesarcuellar.ledger.payments.rail.RailAnswer;
import com.iamcesarcuellar.ledger.payments.rail.ReturnOrder;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The rail as the ledger's port sees it, in the tests (ADR 130): what the ledger asks the rail (enrollments, keys, returns,
 * status queries) is answered here, in memory, the way the simulated rail answers, and each test may script the next
 * answers of a participant: a rejection, no answer at all, or an answer lost after the rail did the work (it settles,
 * the ledger is not told, and a later status query says so). What the rail sends the ledger (transfers and their
 * settlement) goes over HTTP, signed, from {@link TestRailDesk}, which records here what it delivered.
 */
public final class TestRail implements InstantPaymentRail {

    /**
     * How the rail answers the next call of a kind: as it should, rejected, silent, or done with its answer lost; or the
     * call fails with an error of its own, as a defect of the adapter would (keys and returns).
     */
    public enum Script {
        SETTLE,
        REJECT,
        NO_ANSWER,
        LOST_ANSWER,
        PENDING,
        FAIL
    }

    /** A transfer the rail delivered to a participant, and how the rail stands on it. */
    public record Delivered(
            String participantId,
            String transactionId,
            String messageId,
            String endToEndId,
            long amount,
            RailAnswer.Outcome outcome,
            StatusReason reason,
            java.time.Instant settledAt) {}

    /** A return the rail received (a whole return or a refund), and how it ended there. */
    public record Received(String participantId, ReturnOrder order, RailAnswer answer) {}

    private final Clock clock;
    private final AtomicInteger participants = new AtomicInteger(100_000);
    private final Map<UUID, String> enrolled = new ConcurrentHashMap<>();
    private final java.util.Set<UUID> silentEnrollments = ConcurrentHashMap.newKeySet();
    private final Map<String, String> directory = new ConcurrentHashMap<>();
    private final Map<String, String> holders = new ConcurrentHashMap<>();
    private final Map<String, Delivered> transfers = new ConcurrentHashMap<>();
    private final Map<String, Received> returns = new ConcurrentHashMap<>();
    private final Map<String, Deque<Script>> returnScripts = new ConcurrentHashMap<>();
    private final Map<String, Deque<Script>> keyScripts = new ConcurrentHashMap<>();
    private final Map<String, Deque<Script>> statusScripts = new ConcurrentHashMap<>();
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private final Map<UUID, String> keys = new ConcurrentHashMap<>();

    TestRail(Clock clock) {
        this.clock = clock;
    }

    /** The signing key the organization brought to its first enrollment (ADR 174), as the rail received it. */
    public String signingKeyOf(UUID organizationId) {
        return keys.get(organizationId);
    }

    @Override
    public Enrollment enroll(UUID organizationId, String name, String signingKey) {
        calls.add("enroll " + organizationId);
        keys.putIfAbsent(organizationId, signingKey);
        if (silentEnrollments.remove(organizationId)) {
            return new Enrollment(null);
        }
        return new Enrollment(enrolled.computeIfAbsent(
                organizationId, organization -> Integer.toString(participants.incrementAndGet())));
    }

    /** The rail will not answer the organization's next enrollment. */
    public void silenceNextEnrollment(UUID organizationId) {
        silentEnrollments.add(organizationId);
    }

    /** Whether the organization asked the rail to enroll it. */
    public boolean askedToEnroll(UUID organizationId) {
        return calls.contains("enroll " + organizationId);
    }

    @Override
    public KeyRegistration registerKey(
            String participantId,
            KeyType type,
            String value,
            String accountReference,
            String holderName,
            boolean merchant) {
        calls.add("register-key " + participantId + " " + type + " " + value);
        Script script = next(keyScripts, participantId);
        if (script == Script.FAIL) {
            throw new IllegalStateException("failure (test)");
        }
        if (script == Script.NO_ANSWER) {
            return new KeyRegistration(KeyRegistration.Result.NO_ANSWER);
        }
        String key = type + ":" + value;
        String owner = directory.putIfAbsent(key, participantId + "/" + accountReference);
        if (owner != null && !owner.equals(participantId + "/" + accountReference)) {
            return new KeyRegistration(KeyRegistration.Result.TAKEN);
        }
        holders.put(key, holderName);
        return new KeyRegistration(
                script == Script.LOST_ANSWER ? KeyRegistration.Result.NO_ANSWER : KeyRegistration.Result.DONE);
    }

    /** A key of the rail's directory: whose participant and account it names, and its holder's name. */
    public record DirectoryEntry(String participantId, String accountReference, String holderName) {}

    /** Resolves a key as the rail's directory does; empty when no participant has it. */
    public java.util.Optional<DirectoryEntry> resolve(KeyType type, String value) {
        String key = type + ":" + value;
        String owner = directory.get(key);
        if (owner == null) {
            return java.util.Optional.empty();
        }
        int slash = owner.indexOf('/');
        return java.util.Optional.of(
                new DirectoryEntry(owner.substring(0, slash), owner.substring(slash + 1), holders.get(key)));
    }

    @Override
    public KeyRegistration cancelKey(String participantId, KeyType type, String value) {
        calls.add("cancel-key " + participantId + " " + type + " " + value);
        Script script = next(keyScripts, participantId);
        if (script == Script.FAIL) {
            throw new IllegalStateException("failure (test)");
        }
        if (script == Script.NO_ANSWER) {
            return new KeyRegistration(KeyRegistration.Result.NO_ANSWER);
        }
        directory.computeIfPresent(
                type + ":" + value, (key, owner) -> owner.startsWith(participantId + "/") ? null : owner);
        return new KeyRegistration(
                script == Script.LOST_ANSWER ? KeyRegistration.Result.NO_ANSWER : KeyRegistration.Result.DONE);
    }

    @Override
    public RailAnswer sendReturn(String participantId, ReturnOrder order) {
        calls.add("return " + participantId + " " + order.messageId());
        Received existing = returns.get(order.messageId());
        if (existing != null) {
            // The same return message again: the rail answers what it decided the first time (ADR 36).
            return existing.answer();
        }
        Script script = next(returnScripts, participantId);
        RailAnswer answer = switch (script) {
            case SETTLE, LOST_ANSWER -> RailAnswer.settled(clock.instant());
            case REJECT -> RailAnswer.rejected(StatusReason.MS03);
            case PENDING -> RailAnswer.of(RailAnswer.Outcome.PENDING);
            case NO_ANSWER -> null;
            case FAIL -> throw new IllegalStateException("failure (test)");
        };
        if (answer == null) {
            return RailAnswer.of(RailAnswer.Outcome.NO_ANSWER);
        }
        returns.put(order.messageId(), new Received(participantId, order, answer));
        return script == Script.LOST_ANSWER ? RailAnswer.of(RailAnswer.Outcome.NO_ANSWER) : answer;
    }

    @Override
    public RailAnswer transferStatus(String participantId, String transactionId, String messageId) {
        calls.add("transfer-status " + participantId + " " + transactionId);
        Script script = next(statusScripts, participantId);
        if (script == Script.NO_ANSWER) {
            return RailAnswer.of(RailAnswer.Outcome.NO_ANSWER);
        }
        Delivered delivered = transfers.get(transactionId);
        if (delivered == null || !Objects.equals(delivered.participantId(), participantId)) {
            return RailAnswer.of(RailAnswer.Outcome.NOT_FOUND);
        }
        return switch (delivered.outcome()) {
            case SETTLED -> RailAnswer.settled(delivered.settledAt());
            case REJECTED -> RailAnswer.rejected(delivered.reason());
            default -> RailAnswer.of(RailAnswer.Outcome.PENDING);
        };
    }

    @Override
    public RailAnswer returnStatus(String participantId, String returnMessageId) {
        calls.add("return-status " + participantId + " " + returnMessageId);
        Script script = next(statusScripts, participantId);
        if (script == Script.NO_ANSWER) {
            return RailAnswer.of(RailAnswer.Outcome.NO_ANSWER);
        }
        Received received = returns.get(returnMessageId);
        if (received == null || !received.participantId().equals(participantId)) {
            return RailAnswer.of(RailAnswer.Outcome.NOT_FOUND);
        }
        return received.answer();
    }

    /** The participant the rail gave the organization, once it enrolled. */
    public String participantOf(UUID organizationId) {
        return enrolled.get(organizationId);
    }

    /** Scripts the next answers to returns and refunds of the participant, in order. */
    public void nextReturns(String participantId, Script... scripts) {
        returnScripts.computeIfAbsent(participantId, id -> new ArrayDeque<>()).addAll(List.of(scripts));
    }

    /** Scripts the next answers to key registrations and cancellations of the participant, in order. */
    public void nextKeys(String participantId, Script... scripts) {
        keyScripts.computeIfAbsent(participantId, id -> new ArrayDeque<>()).addAll(List.of(scripts));
    }

    /** Scripts the next answers to status queries of the participant, in order (only NO_ANSWER changes anything). */
    public void nextStatuses(String participantId, Script... scripts) {
        statusScripts.computeIfAbsent(participantId, id -> new ArrayDeque<>()).addAll(List.of(scripts));
    }

    /** Records what the rail delivered, as {@link TestRailDesk} sends it. */
    void delivered(Delivered transfer) {
        transfers.put(transfer.transactionId(), transfer);
    }

    /** Settles, at the rail, a transfer it delivered (its notice may or may not reach the ledger). */
    void decideTransfer(String transactionId, RailAnswer.Outcome outcome, StatusReason reason, java.time.Instant at) {
        transfers.computeIfPresent(
                transactionId,
                (id, transfer) -> new Delivered(
                        transfer.participantId(),
                        transfer.transactionId(),
                        transfer.messageId(),
                        transfer.endToEndId(),
                        transfer.amount(),
                        outcome,
                        reason,
                        at));
    }

    /** What the rail delivered to the participant, in the order it settled (pending ones last). */
    public List<Delivered> transfersOf(String participantId) {
        return transfers.values().stream()
                .filter(transfer -> transfer.participantId().equals(participantId))
                .sorted(java.util.Comparator.comparing((Delivered transfer) ->
                                transfer.settledAt() == null ? java.time.Instant.MAX : transfer.settledAt())
                        .thenComparing(Delivered::transactionId))
                .toList();
    }

    /** The returns the rail received from the participant, as it decided them. */
    public List<Received> returnsOf(String participantId) {
        return returns.values().stream()
                .filter(received -> received.participantId().equals(participantId))
                .toList();
    }

    /** Every call the ledger made, in order, for the tests that count them. */
    public List<String> calls() {
        return List.copyOf(calls);
    }

    private static Script next(Map<String, Deque<Script>> scripts, String participantId) {
        Deque<Script> queue = scripts.get(participantId);
        if (queue == null) {
            return Script.SETTLE;
        }
        synchronized (queue) {
            Script script = queue.pollFirst();
            return script == null ? Script.SETTLE : script;
        }
    }
}
