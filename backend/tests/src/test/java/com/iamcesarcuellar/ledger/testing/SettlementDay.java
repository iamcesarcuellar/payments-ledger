package com.iamcesarcuellar.ledger.testing;

import com.iamcesarcuellar.ledger.payments.rail.RailAnswer;
import com.iamcesarcuellar.ledger.simulator.messages.StatementMessages;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A day of the rail for one participant, as the simulated rail closes it (ADR 88, 97): the lines of what the rail settled
 * for the participant since its last file (each transfer it received, each return it sent), and the file that says them.
 * A test may put differences in the file on purpose, of the five kinds the simulator puts: a line omitted, a phantom line,
 * an amount altered, a line duplicated, or a line left for the next day's file (late). The file is written with the
 * simulator's own writer (camt.053) and put in the participant's mailbox.
 */
public final class SettlementDay {

    private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");
    private static final Map<String, Previous> PREVIOUS = new ConcurrentHashMap<>();

    /** What the rail settled: a transfer received (credit) or a return sent (debit). */
    public record Line(
            String kind,
            String direction,
            long amount,
            Instant settledAt,
            String reference,
            String endToEndId,
            String originalTransactionId) {}

    private record Previous(
            int sequence, long closing, Instant periodTo, LocalDate date, Set<String> included, List<Line> late) {}

    private final String participantId;
    private final List<Line> settled;
    private final List<Line> file;
    private final List<Line> late = new ArrayList<>();

    private SettlementDay(String participantId, List<Line> settled) {
        this.participantId = participantId;
        this.settled = List.copyOf(settled);
        this.file = new ArrayList<>(settled);
    }

    /** What the rail settled for the participant since its last file, and lines left late by that file. */
    public static SettlementDay of(String participantId) {
        Previous previous = PREVIOUS.get(participantId);
        Set<String> included = previous == null ? Set.of() : previous.included();
        List<Line> lines = new ArrayList<>(previous == null ? List.of() : previous.late());
        TestRail rail = TestApplication.bean(TestRail.class);
        Instant now = TestApplication.CLOCK.instant();
        for (TestRail.Delivered transfer : rail.transfersOf(participantId)) {
            if (transfer.outcome() == RailAnswer.Outcome.SETTLED
                    && !included.contains(transfer.transactionId())
                    && !transfer.settledAt().isAfter(now)) {
                lines.add(new Line(
                        "transfer",
                        "credit",
                        transfer.amount(),
                        transfer.settledAt(),
                        transfer.transactionId(),
                        transfer.endToEndId(),
                        null));
            }
        }
        for (TestRail.Received received : rail.returnsOf(participantId)) {
            if (received.answer().outcome() == RailAnswer.Outcome.SETTLED
                    && !included.contains(received.order().returnId())
                    && !received.answer().settledAt().isAfter(now)) {
                lines.add(new Line(
                        "return",
                        "debit",
                        received.order().amount(),
                        received.answer().settledAt(),
                        received.order().returnId(),
                        null,
                        received.order().transactionId()));
            }
        }
        lines.sort(java.util.Comparator.comparing(Line::settledAt).thenComparing(Line::reference));
        return new SettlementDay(participantId, lines);
    }

    /** What the rail settled in the day, as it happened. */
    public List<Line> settled() {
        return settled;
    }

    /** What the file will say. */
    public List<Line> file() {
        return List.copyOf(file);
    }

    /** The file leaves out the line (missing in the rail). */
    public SettlementDay omit(int index) {
        file.remove(index);
        return this;
    }

    /** The file leaves out the first transfer it would carry. */
    public SettlementDay omitFirstTransfer() {
        for (int index = 0; index < file.size(); index++) {
            if (file.get(index).kind().equals("transfer")) {
                file.remove(index);
                return this;
            }
        }
        throw new AssertionError("The day has no transfer to omit");
    }

    /** The file carries a transfer the rail never settled for the ledger (missing in the ledger). */
    public SettlementDay addPhantom(long amount) {
        String id = "TXPHANTOM" + UUID.randomUUID().toString().replace("-", "").substring(0, 23);
        file.add(new Line(
                "transfer",
                "credit",
                amount,
                TestApplication.CLOCK.instant().minusMillis(1),
                id,
                "E2EPHANTOM" + id.substring(9, 31),
                null));
        return this;
    }

    /** The file says another amount for the line. */
    public SettlementDay alter(int index, long amount) {
        Line line = file.get(index);
        file.set(
                index,
                new Line(
                        line.kind(),
                        line.direction(),
                        amount,
                        line.settledAt(),
                        line.reference(),
                        line.endToEndId(),
                        line.originalTransactionId()));
        return this;
    }

    /** The file carries the line twice. */
    public SettlementDay duplicate(int index) {
        file.add(index + 1, file.get(index));
        return this;
    }

    /** The line is left out of this file and comes in the next day's (late). */
    public SettlementDay late(int index) {
        late.add(file.remove(index));
        return this;
    }

    /** Writes the file and puts it in the participant's mailbox; answers its sequence. */
    public int publish() {
        Previous previous = PREVIOUS.get(participantId);
        Instant periodTo = TestApplication.CLOCK.instant();
        Instant periodFrom = previous != null
                ? previous.periodTo()
                : file.stream()
                        .map(Line::settledAt)
                        .min(Instant::compareTo)
                        .orElse(periodTo)
                        .minus(Duration.ofSeconds(1));
        if (!periodTo.isAfter(periodFrom)) {
            periodTo = periodFrom.plusMillis(1);
        }
        LocalDate date = LocalDate.ofInstant(periodTo, COLOMBIA);
        if (previous != null && !date.isAfter(previous.date())) {
            date = previous.date().plusDays(1);
        }
        int sequence = previous == null ? 1 : previous.sequence() + 1;
        long opening = previous == null ? 0 : previous.closing();
        long credits = 0;
        long debits = 0;
        int creditCount = 0;
        int debitCount = 0;
        List<StatementMessages.Line> lines = new ArrayList<>();
        for (Line line : file) {
            if (line.direction().equals("credit")) {
                credits += line.amount();
                creditCount++;
            } else {
                debits += line.amount();
                debitCount++;
            }
            lines.add(new StatementMessages.Line(
                    lines.size() + 1,
                    line.kind(),
                    line.direction(),
                    line.amount(),
                    date,
                    line.settledAt(),
                    line.reference(),
                    line.endToEndId(),
                    line.originalTransactionId()));
        }
        String messageId =
                "STMT" + UUID.randomUUID().toString().replace("-", "").substring(0, 28);
        long closing = opening + credits - debits;
        TestApplication.bean(TestSettlementFiles.class)
                .publish(
                        new StatementMessages.Header(
                                messageId,
                                participantId,
                                sequence,
                                date,
                                periodFrom,
                                periodTo,
                                opening,
                                closing,
                                creditCount,
                                credits,
                                debitCount,
                                debits),
                        lines);
        Set<String> included = new HashSet<>(previous == null ? Set.of() : previous.included());
        settled.forEach(line -> included.add(line.reference()));
        PREVIOUS.put(participantId, new Previous(sequence, closing, periodTo, date, included, List.copyOf(late)));
        return sequence;
    }
}
