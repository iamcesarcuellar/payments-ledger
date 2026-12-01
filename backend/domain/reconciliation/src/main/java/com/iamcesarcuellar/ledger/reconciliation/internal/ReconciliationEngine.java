package com.iamcesarcuellar.ledger.reconciliation.internal;

import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.ledger.LedgerTurnover;
import com.iamcesarcuellar.ledger.reconciliation.DifferenceType;
import com.iamcesarcuellar.ledger.reconciliation.internal.DifferenceRepository.Difference;
import com.iamcesarcuellar.ledger.reconciliation.internal.DifferenceRepository.HistoryEvent;
import com.iamcesarcuellar.ledger.reconciliation.internal.ElementRepository.State;
import com.iamcesarcuellar.ledger.reconciliation.internal.LedgerLineRepository.LedgerLine;
import com.iamcesarcuellar.ledger.reconciliation.internal.LedgerLineRepository.Sums;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationConfiguration.ReconciliationProperties;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationParticipantRepository.Participant;
import com.iamcesarcuellar.ledger.reconciliation.internal.ResolutionRepository.Resolution;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.FileLine;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.Photo;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.SettlementFile;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Matches and types (ADR 92, 93). The result is a function of two sets, the lines of the files and the lines of the
 * rail clearing account, not of the order they arrived in, and running it again changes nothing.
 *
 * <p><b>Elements.</b> Every line of a reconciled file and every line of the ledger that is due belongs to one element:
 * an operation of the rail by its reference and direction (a credit of the file is a debit of the clearing account), a
 * line a file repeats, or a line of the ledger without a reference together with its reversal. What an element lacks
 * for both sides to say the same, its residual, is what the file says minus what the ledger says minus what approved
 * adjustments added; an element with a residual has exactly one open difference, of that amount.
 *
 * <p><b>When.</b> A file is reconciled once it is validated, the files before it are reconciled, and the ledger's copy
 * is complete up to the file's cut (the consumer has every line recorded before it): the consumer's delay never makes a
 * difference up. Reconciling a file, as of its cut, in one transaction: its lines join their elements (a reference and
 * direction an earlier line of a file carries is a duplicate); the ledger's lines recorded before the cut join theirs;
 * every element touched is evaluated. Then, as for any later run, the lines recorded after the cut whose element is due
 * join it, in the order they were recorded, up to the instant the copy is complete: what was missing and arrives after
 * the cut, or a reversal, closes its difference on its own, as late or as reversed, with how long it took.
 *
 * <p><b>Types.</b> A residual that undoes exactly what the element's approved adjustments added is late (its entry undoes
 * the adjustment); otherwise a duplicate line is duplicate, both sides present is amount_mismatch, only the file's is
 * missing_in_ledger and only the ledger's is missing_in_rail. A difference that changes amount closes (as late, or as
 * reversed) and the rest, if any, opens as a new one; a pending proposal of a difference that closes on its own is
 * cancelled with that reason.
 */
@Service
public class ReconciliationEngine {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationEngine.class);

    /** What a run of one organization did. */
    public enum Outcome {
        /** A file was reconciled. */
        RECONCILED,
        /** A file waits for the consumer to reach its cut. */
        WAITING,
        /** No file to reconcile. */
        NONE
    }

    /** What arrived for an element in one pass: its line of a file, lines of the ledger (the latest instant), a reversal. */
    private record Arrival(boolean file, Instant latestLedger, boolean reversal) {

        static Arrival ofFile() {
            return new Arrival(true, null, false);
        }

        static Arrival ofLedger(LedgerLine line) {
            return new Arrival(false, line.recordedAt(), "reversal".equals(line.entryKind()));
        }

        Arrival and(Arrival other) {
            Instant latest = latestLedger == null
                    ? other.latestLedger
                    : other.latestLedger == null || latestLedger.isAfter(other.latestLedger)
                            ? latestLedger
                            : other.latestLedger;
            return new Arrival(file || other.file, latest, reversal || other.reversal);
        }
    }

    private final ReconciliationParticipantRepository participants;
    private final SettlementFileRepository files;
    private final LedgerLineRepository ledgerLines;
    private final ElementRepository elements;
    private final DifferenceRepository differences;
    private final ResolutionRepository resolutions;
    private final LedgerTurnover turnover;
    private final ProofService proofs;
    private final ReconciliationEvents events;
    private final ReconciliationMetrics metrics;
    private final ReconciliationProperties properties;
    private final ObservationRegistry observations;
    private final JsonMapper json;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public ReconciliationEngine(
            ReconciliationParticipantRepository participants,
            SettlementFileRepository files,
            LedgerLineRepository ledgerLines,
            ElementRepository elements,
            DifferenceRepository differences,
            ResolutionRepository resolutions,
            LedgerTurnover turnover,
            ProofService proofs,
            ReconciliationEvents events,
            ReconciliationMetrics metrics,
            ReconciliationProperties properties,
            ObservationRegistry observations,
            JsonMapper json,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.participants = participants;
        this.files = files;
        this.ledgerLines = ledgerLines;
        this.elements = elements;
        this.differences = differences;
        this.resolutions = resolutions;
        this.turnover = turnover;
        this.proofs = proofs;
        this.events = events;
        this.metrics = metrics;
        this.properties = properties;
        this.observations = observations;
        this.json = json;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** Every organization: its files in order, as many as are ready, then what arrived after the last cut. */
    public void runAll() {
        for (Participant participant : participants.all()) {
            try {
                run(participant.organizationId());
            } catch (RuntimeException failed) {
                log.warn(
                        "Reconciliation of organization {} could not run this time: {}",
                        participant.organizationId(),
                        failed.getMessage());
            }
        }
    }

    /** One organization: its files in order, as many as are ready, then what arrived after the last cut. */
    public void run(UUID organizationId) {
        for (int round = 0; round < properties.filesPerRun(); round++) {
            Outcome outcome = Observation.createNotStarted("ledger.reconciliation.reconcile", observations)
                    .contextualName("reconcile a settlement file")
                    .observe(() -> transactions.execute(status -> reconcileNext(organizationId)));
            if (outcome != Outcome.RECONCILED) {
                break;
            }
        }
        transactions.executeWithoutResult(status -> arrivals(organizationId));
    }

    /** Reconciles the organization's next file when it is ready, in the caller's transaction. */
    Outcome reconcileNext(UUID organizationId) {
        Participant participant = participants.lock(organizationId).orElseThrow();
        Optional<SettlementFile> candidate = files.nextValidated(organizationId);
        if (candidate.isEmpty()) {
            return Outcome.NONE;
        }
        SettlementFile file = files.lock(candidate.get().id()).orElseThrow();
        Optional<SettlementFile> last = files.lastReconciled(organizationId);
        int expected = last.map(found -> found.sequence() + 1).orElse(file.sequence());
        if (file.sequence() != expected || (last.isEmpty() && file.sequence() != 1)) {
            return Outcome.NONE;
        }
        Instant cut = file.periodTo();
        if (!completeBefore(participant, cut)) {
            return Outcome.WAITING;
        }
        Instant now = now();
        Map<String, Arrival> touched = new LinkedHashMap<>();
        Set<String> primaries = new HashSet<>();
        // 1. The file's lines join their elements; a reference and direction an earlier line carries is a duplicate.
        for (FileLine line : files.lines(file.id())) {
            String element = ElementRepository.ofReference(line.direction(), line.reference());
            boolean primary = !primaries.contains(element) && !elements.hasPrimary(organizationId, element);
            if (!primary) {
                element = ElementRepository.ofDuplicate(file.id(), line.lineNo());
            } else {
                primaries.add(element);
            }
            elements.attachFileLine(organizationId, line, element, primary, now);
            touched.merge(element, Arrival.ofFile(), Arrival::and);
        }
        // 2. The ledger's lines recorded before the cut join theirs.
        for (LedgerLine line : ledgerLines.unattached(organizationId, cut)) {
            String element = ElementRepository.ofLedgerLine(line);
            elements.attachLedgerLine(line, element, now);
            touched.merge(element, Arrival.ofLedger(line), Arrival::and);
        }
        // 3. Each element touched, as of the cut.
        Map<String, Integer> opened = new TreeMap<>();
        for (Map.Entry<String, Arrival> element : touched.entrySet()) {
            evaluate(participant, file, element.getKey(), element.getValue(), cut, cut, opened);
        }
        // 4. What was recorded after the cut and is due, up to the instant the copy is complete.
        Instant mark = watermark(participant);
        if (mark != null && mark.isAfter(cut)) {
            attachArrivals(participant, file, cut, mark, opened);
        }
        // 5. The photo, read with the organization's row locked, and the file applied once.
        int matched = elements.matchedLines(organizationId, file.id());
        ProofService.Proof proof = proofs.compute(participant, file);
        Photo photo = new Photo(
                proof.ledgerBalance(),
                proof.inTransit(),
                proof.openAmount(),
                proof.unexplained(),
                matched,
                json.writeValueAsString(opened));
        files.reconciled(file.id(), now, photo);
        events.reconciled(participant.clearingAccount(), file, photo, opened);
        metrics.matched(matched);
        metrics.reconciledAfter(Duration.between(file.receivedAt(), now));
        if (proof.unexplained() != 0) {
            log.error(
                    "Settlement file {} of organization {} reconciled with {} that nothing explains: a defect",
                    file.sequence(),
                    organizationId,
                    proof.unexplained());
        }
        log.info(
                "Settlement file {} of organization {} reconciled: {} lines matched, differences opened {}",
                file.sequence(),
                organizationId,
                matched,
                opened);
        return Outcome.RECONCILED;
    }

    /** After the last reconciled file: the lines recorded since that are due, up to the instant the copy is complete. */
    void arrivals(UUID organizationId) {
        Participant participant = participants.lock(organizationId).orElseThrow();
        Optional<SettlementFile> last = files.lastReconciled(organizationId);
        if (last.isEmpty()) {
            return;
        }
        Instant mark = watermark(participant);
        if (mark == null) {
            return;
        }
        attachArrivals(participant, last.get(), last.get().periodTo(), mark, new TreeMap<>());
    }

    /**
     * Joins to their elements the lines recorded before the mark that belong to none yet: those recorded before the cut
     * (they committed late) always, those after it when their element is due; the rest stay in transit.
     */
    private void attachArrivals(
            Participant participant, SettlementFile file, Instant cut, Instant mark, Map<String, Integer> opened) {
        UUID organizationId = participant.organizationId();
        Instant now = now();
        Map<String, Arrival> touched = new LinkedHashMap<>();
        Map<String, Instant> dueAt = new LinkedHashMap<>();
        for (LedgerLine line : ledgerLines.unattached(organizationId, mark)) {
            String element = ElementRepository.ofLedgerLine(line);
            boolean beforeCut = line.recordedAt().isBefore(cut);
            if (!beforeCut && !touched.containsKey(element) && !elements.isDue(organizationId, element)) {
                continue;
            }
            elements.attachLedgerLine(line, element, now);
            touched.merge(element, Arrival.ofLedger(line), Arrival::and);
            dueAt.putIfAbsent(element, beforeCut ? cut : line.recordedAt());
        }
        for (Map.Entry<String, Arrival> element : touched.entrySet()) {
            Arrival arrival = element.getValue();
            evaluate(participant, file, element.getKey(), arrival, cut, dueAt.get(element.getKey()), opened);
        }
    }

    /**
     * Opens, keeps or closes the element's difference so that an element with a residual has one open difference of that
     * amount and one without has none. {@code cut} is the instant a file line arrives as of; {@code dueAt} the instant a
     * difference opened now is found as of.
     */
    private void evaluate(
            Participant participant,
            SettlementFile file,
            String element,
            Arrival arrival,
            Instant cut,
            Instant dueAt,
            Map<String, Integer> opened) {
        UUID organizationId = participant.organizationId();
        State state = elements.state(organizationId, element);
        long residual = state.residual();
        Optional<Difference> open = differences.lockOpen(organizationId, element);
        Instant appearedAt = arrival.file() ? cut : arrival.latestLedger();
        Instant foundAt = dueAt;
        if (open.isPresent()) {
            if (open.get().amount() == residual) {
                return;
            }
            String how = arrival.reversal() && !arrival.file() ? "reversed" : "late";
            long lateBy =
                    Math.max(0, Duration.between(open.get().dueAt(), appearedAt).toMillis());
            closeOnItsOwn(participant, open.get(), how, lateBy);
            foundAt = appearedAt;
        }
        if (residual == 0) {
            return;
        }
        Optional<Difference> undone = state.adjusted() != 0 && residual == -state.adjusted()
                ? differences.lastAdjusted(organizationId, element)
                : Optional.empty();
        DifferenceType type;
        if (undone.isPresent()) {
            type = DifferenceType.LATE;
        } else if (element.startsWith("dup:")) {
            type = DifferenceType.DUPLICATE;
        } else if (state.fileLines() > 0 && state.ledgerLines() > 0) {
            type = DifferenceType.AMOUNT_MISMATCH;
        } else if (state.fileLines() > 0) {
            type = DifferenceType.MISSING_IN_LEDGER;
        } else {
            type = DifferenceType.MISSING_IN_RAIL;
        }
        String cause = type == DifferenceType.LATE
                ? (arrival.file() ? "rail" : arrival.reversal() ? "reversal" : "ledger")
                : null;
        Instant now = now();
        Optional<FileLine> line = elements.fileLineOf(organizationId, element);
        // A duplicate's element is its line; its reference is still the operation's, the one the line carries.
        String reference = ElementRepository.referenceOf(element);
        if (reference == null) {
            reference = line.map(FileLine::reference).orElse(null);
        }
        Difference difference = new Difference(
                Ids.newId(now),
                organizationId,
                element,
                type.code(),
                residual,
                reference,
                file.id(),
                line.map(FileLine::fileId).orElse(null),
                line.map(FileLine::lineNo).orElse(null),
                cause,
                undone.map(Difference::id).orElse(null),
                foundAt == null ? cut : foundAt,
                now,
                "open",
                null,
                null,
                null);
        differences.insert(difference);
        for (LedgerLine ledgerLine : elements.ledgerLinesOf(organizationId, element)) {
            differences.insertLedgerLine(difference.id(), ledgerLine.entryId(), ledgerLine.lineNo());
        }
        differences.insertEvent(
                new HistoryEvent(Ids.newId(now), difference.id(), "opened", Actors.SYSTEM, null, type.code(), now));
        events.opened(participant.clearingAccount(), difference);
        metrics.differenceOpened(type.code());
        opened.merge(type.code(), 1, Integer::sum);
    }

    /** Closes a difference whose missing part arrived (late) or whose line was reversed, cancelling its pending proposal. */
    private void closeOnItsOwn(Participant participant, Difference difference, String how, long lateByMs) {
        Instant now = clock.instant();
        // The history is read in the order of its instants: each change of one action a millisecond after the one
        // before.
        Instant stamp = now();
        Optional<Resolution> pending = resolutions.pendingOf(difference.id());
        if (pending.isPresent()) {
            resolutions.decided(pending.get().id(), ResolutionRepository.CANCELLED, Actors.SYSTEM, null, how, now);
            differences.insertEvent(new HistoryEvent(
                    Ids.newId(stamp),
                    difference.id(),
                    "cancelled",
                    Actors.SYSTEM,
                    pending.get().id(),
                    how,
                    stamp));
            metrics.resolution(ResolutionRepository.CANCELLED);
            stamp = stamp.plusMillis(1);
        }
        differences.close(difference.id(), how, lateByMs, now);
        differences.insertEvent(
                new HistoryEvent(Ids.newId(stamp), difference.id(), "closed", Actors.SYSTEM, null, how, stamp));
        events.closed(
                participant.clearingAccount(),
                difference,
                how,
                lateByMs,
                null,
                null,
                pending.map(Resolution::id).orElse(null));
        metrics.differenceClosed(difference.type(), how);
    }

    /** Whether the ledger's copy has every line of the clearing account recorded before the instant (ADR 92). */
    boolean completeBefore(Participant participant, Instant instant) {
        LedgerTurnover.Split split =
                turnover.split(participant.organizationId(), participant.clearingAccount(), instant);
        Sums sums = ledgerLines.sumsBefore(participant.organizationId(), participant.clearingAccount(), instant);
        return split.debitsBefore() == sums.debits() && split.creditsBefore() == sums.credits();
    }

    /** The latest instant the copy is complete up to: a moment ago, when it is; none otherwise. */
    private Instant watermark(Participant participant) {
        Instant mark = clock.instant().minus(properties.watermarkMargin()).truncatedTo(ChronoUnit.MILLIS);
        return completeBefore(participant, mark) ? mark : null;
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    /** The organizations whose reconciliation the worker runs. */
    List<Participant> organizations() {
        return participants.all();
    }
}
