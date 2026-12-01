package com.iamcesarcuellar.ledger.simulator.settlement;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.simulator.messages.StatementMessages;
import com.iamcesarcuellar.ledger.simulator.rail.Participant;
import com.iamcesarcuellar.ledger.simulator.rail.ParticipantRepository;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Close;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Day;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Difference;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Request;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Settlement;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Statement;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.StatementLine;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The rail's settlement day (ADR 88). Its date moves only when someone closes the day, one calendar day per close; the
 * rail models no hours and no holidays. Closing the day of date D, in one transaction that holds the date exclusively
 * (every settlement in flight finishes first, and the next ones wait and take D + 1):
 *
 * <ol>
 *   <li>for every ledger participant, in the order of their identifiers, the file of D is built: what it settled on D,
 *       plus the lines the file before held back as late, with the differences asked for this file (ADR 97); its period
 *       runs from the end of its file before (its enrollment, for its first) to this close; it opens at the closing
 *       balance of its file before (zero for its first) and closes at its opening plus its credits minus its debits;</li>
 *   <li>the file is written once, with its SHA-256, and published in the participant's mailbox (twice, as two entries,
 *       under the fault repeated_file); a participant that settled nothing gets its file too, so its numbers have no
 *       gaps;</li>
 *   <li>the date moves to D + 1.</li>
 * </ol>
 */
@Service
public class SettlementDay {

    private static final Logger log = LoggerFactory.getLogger(SettlementDay.class);

    public static final String REPEATED_FILE = "repeated_file";
    public static final List<String> FAULTS = List.of(REPEATED_FILE);

    private final SettlementRepository settlements;
    private final ParticipantRepository participants;
    private final SettlementMetrics metrics;
    private final ObservationRegistry observations;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public SettlementDay(
            SettlementRepository settlements,
            ParticipantRepository participants,
            SettlementMetrics metrics,
            ObservationRegistry observations,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.settlements = settlements;
        this.participants = participants;
        this.metrics = metrics;
        this.observations = observations;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** Closes the current settlement day and answers what the close did. */
    public Close close() {
        Close close = Observation.createNotStarted("rail.settlement.close", observations)
                .contextualName("close settlement day")
                .observe(() -> transactions.execute(status -> closeDay()));
        metrics.dayClosed(close);
        log.info(
                "Settlement day {} closed: {} files, {} lines, {} differences put{}; next day {}",
                close.settlementDate(),
                close.files(),
                close.lines(),
                close.differences(),
                close.repeated() ? ", files published twice" : "",
                close.nextDate());
        return close;
    }

    private Close closeDay() {
        Day day = settlements.lockDay();
        LocalDate date = day.settlementDate();
        // The cut, in milliseconds like every instant the ledger compares with it, and always after the last close.
        Instant cut = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        Instant last = day.updatedAt().truncatedTo(ChronoUnit.MILLIS);
        if (!cut.isAfter(last)) {
            cut = last.plusMillis(1);
        }
        boolean repeated = settlements.takeFault(REPEATED_FILE, cut);
        int files = 0;
        int lines = 0;
        int differences = 0;
        for (Participant participant : participants.all()) {
            if (participant.isExternal()) {
                continue;
            }
            Written written = writeFile(participant, date, cut, repeated);
            files++;
            lines += written.lines();
            differences += written.differences();
        }
        LocalDate next = date.plusDays(1);
        settlements.advance(next, cut);
        Close close = new Close(date, next, cut, files, lines, differences, repeated);
        settlements.recordClose(close);
        return close;
    }

    /** What writing one file did: its lines, and the differences put in it. */
    private record Written(int lines, int differences) {}

    private Written writeFile(Participant participant, LocalDate date, Instant cut, boolean repeated) {
        Optional<Statement> previous = settlements.lastStatement(participant.id());
        Instant from = previous.map(Statement::periodTo).orElse(participant.createdAt());
        if (!from.isBefore(cut)) {
            from = cut.minusMillis(1);
        }
        List<Settlement> ofTheDay = settlements.settledOn(participant.id(), date);
        List<Settlement> carried =
                previous.map(file -> settlements.lateFrom(file.id())).orElse(List.of());
        Request request = settlements.takeRequest(participant.id());
        StatementPlan plan = StatementPlan.of(participant.id(), date, cut, ofTheDay, carried, request);

        int creditCount = 0;
        long creditSum = 0;
        int debitCount = 0;
        long debitSum = 0;
        for (StatementLine line : plan.lines()) {
            if ("credit".equals(line.direction())) {
                creditCount++;
                creditSum += line.amount();
            } else {
                debitCount++;
                debitSum += line.amount();
            }
        }
        long opening = previous.map(Statement::closingBalance).orElse(0L);
        int sequence = previous.map(file -> file.sequence() + 1).orElse(1);
        String messageId = Ids.newId(cut).toString().replace("-", "");
        StatementMessages.Header header = new StatementMessages.Header(
                messageId,
                participant.id(),
                sequence,
                date,
                from,
                cut,
                opening,
                opening + creditSum - debitSum,
                creditCount,
                creditSum,
                debitCount,
                debitSum);
        byte[] content = StatementMessages.statement(
                header,
                plan.lines().stream()
                        .map(line -> new StatementMessages.Line(
                                line.lineNo(),
                                line.kind(),
                                line.direction(),
                                line.amount(),
                                line.settlementDate(),
                                line.settledAt(),
                                line.reference(),
                                line.endToEndId(),
                                line.originalTransactionId()))
                        .toList());
        Statement statement = new Statement(
                Ids.newId(cut),
                participant.id(),
                sequence,
                date,
                messageId,
                from,
                cut,
                opening,
                header.closingBalance(),
                creditCount,
                creditSum,
                debitCount,
                debitSum,
                sha256(content),
                content.length,
                cut);
        settlements.insertStatement(statement, content);
        for (StatementLine line : plan.lines()) {
            settlements.insertLine(statement.id(), line);
        }
        int applied = 0;
        for (StatementPlan.PlannedDifference planned : plan.differences()) {
            settlements.insertDifference(new Difference(
                    Ids.newId(cut),
                    statement.id(),
                    participant.id(),
                    planned.kind(),
                    planned.applied(),
                    planned.reference(),
                    planned.settlementId(),
                    planned.direction(),
                    planned.settledAmount(),
                    planned.fileAmount(),
                    planned.lineNo(),
                    planned.note(),
                    cut));
            metrics.differencePut(planned.kind(), planned.applied());
            applied += planned.applied() ? 1 : 0;
        }
        long entry = settlements.nextMailboxSequence(participant.id());
        settlements.publish(participant.id(), entry, statement.id(), false, cut);
        metrics.filePublished(false);
        if (repeated) {
            settlements.publish(participant.id(), entry + 1, statement.id(), true, cut);
            metrics.filePublished(true);
        }
        return new Written(plan.lines().size(), applied);
    }

    static byte[] sha256(byte[] content) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(content);
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
