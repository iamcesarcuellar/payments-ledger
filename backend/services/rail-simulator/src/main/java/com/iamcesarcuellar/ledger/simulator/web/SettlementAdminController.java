package com.iamcesarcuellar.ledger.simulator.web;

import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.problem.InvalidField;
import com.iamcesarcuellar.ledger.simulator.rail.Participant;
import com.iamcesarcuellar.ledger.simulator.rail.ParticipantRepository;
import com.iamcesarcuellar.ledger.simulator.rail.RailProblems;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementDay;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementProblems;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Close;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Day;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Difference;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Fault;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Request;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Statement;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.StatementLine;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The rail's settlement day in the simulator's own API, for the panel's Simulator section and for the demo data (ADR 88,
 * 97): the settlement date and closing the day, each participant's files with their content and lines, its position at
 * the rail and in its last file, the differences asked for its next file and those put in its files, and the mailbox's
 * fault. Like the rest of the simulator's API it has no authentication: it is a tool of the local stack, reached on
 * 127.0.0.1 and through the panel's own origin (ADR 34).
 */
@RestController
@RequestMapping("/api/v1/settlement")
public class SettlementAdminController {

    private static final int MAX_LIMIT = 200;
    private static final int MAX_PER_KIND = 50;

    /** The settlement date in force, the closes so far and the latest one. */
    public record SettlementView(LocalDate settlementDate, int closes, Close lastClose) {}

    /** A file as the panel lists it, with its SHA-256 in hexadecimal. */
    public record FileView(
            UUID id,
            String participantId,
            int sequence,
            LocalDate settlementDate,
            String messageId,
            Instant periodFrom,
            Instant periodTo,
            long openingBalance,
            long closingBalance,
            int creditCount,
            long creditSum,
            int debitCount,
            long debitSum,
            String sha256,
            int size,
            Instant createdAt) {

        static FileView of(Statement file) {
            return new FileView(
                    file.id(),
                    file.participantId(),
                    file.sequence(),
                    file.settlementDate(),
                    file.messageId(),
                    file.periodFrom(),
                    file.periodTo(),
                    file.openingBalance(),
                    file.closingBalance(),
                    file.creditCount(),
                    file.creditSum(),
                    file.debitCount(),
                    file.debitSum(),
                    HexFormat.of().formatHex(file.sha256()),
                    file.size(),
                    file.createdAt());
        }
    }

    /** A file with its lines and the differences put in it. */
    public record FileDetail(FileView file, List<StatementLine> lines, List<Difference> differences) {}

    /** A participant's position: as the rail keeps it (received minus sent) and as its last file closed. */
    public record PositionView(
            String participantId,
            String participantName,
            long railPosition,
            Long lastFileClosing,
            Integer lastFileSequence,
            LocalDate lastFileDate) {}

    /** How many lines of each kind of difference to put in a participant's next file. */
    public record DifferencesRequest(
            Integer omitted, Integer phantom, Integer altered, Integer duplicate, Integer late) {}

    /** A fault's mode: off, for the next close (next) or on until switched off. */
    public record FaultRequest(String mode) {}

    public record Items<T>(List<T> items) {}

    private final SettlementRepository settlements;
    private final SettlementDay day;
    private final ParticipantRepository participants;
    private final Clock clock;

    public SettlementAdminController(
            SettlementRepository settlements, SettlementDay day, ParticipantRepository participants, Clock clock) {
        this.settlements = settlements;
        this.day = day;
        this.participants = participants;
        this.clock = clock;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public SettlementView settlement() {
        Day current = settlements.day();
        List<Close> closes = settlements.closes(1);
        return new SettlementView(
                current.settlementDate(), current.closes(), closes.isEmpty() ? null : closes.getFirst());
    }

    /** Closes the settlement day: writes every participant's file of the date, publishes it and moves the date on. */
    @PostMapping("/day-closes")
    public ResponseEntity<Close> closeDay() {
        return ResponseEntity.status(HttpStatus.CREATED).body(day.close());
    }

    @GetMapping("/day-closes")
    public Items<Close> closes(@RequestParam(defaultValue = "20") int limit) {
        return new Items<>(settlements.closes(limit(limit)));
    }

    /** The files of one participant, or of all, newest first. */
    @GetMapping("/files")
    public Items<FileView> files(
            @RequestParam(required = false) String participantId, @RequestParam(defaultValue = "50") int limit) {
        return new Items<>(
                settlements.statements(blank(participantId) ? null : participantId.strip(), limit(limit)).stream()
                        .map(FileView::of)
                        .toList());
    }

    @GetMapping("/files/{fileId}")
    @Transactional(readOnly = true)
    public FileDetail file(@PathVariable UUID fileId) {
        Statement file = settlements.statement(fileId).orElseThrow(SettlementProblems::fileNotFound);
        return new FileDetail(
                FileView.of(file), settlements.lines(fileId), settlements.differences(null, fileId, MAX_LIMIT));
    }

    /** A file's bytes, the same as when it was written. */
    @GetMapping("/files/{fileId}/content")
    public ResponseEntity<byte[]> content(@PathVariable UUID fileId) {
        Statement file = settlements.statement(fileId).orElseThrow(SettlementProblems::fileNotFound);
        byte[] content = settlements.content(fileId).orElseThrow(SettlementProblems::fileNotFound);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_XML)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename("camt.053-" + file.participantId() + "-" + file.settlementDate() + ".xml")
                                .build()
                                .toString())
                .body(content);
    }

    /** Each ledger participant's position at the rail and in its last file; or one participant's. */
    @GetMapping("/positions")
    @Transactional(readOnly = true)
    public Items<PositionView> positions(@RequestParam(required = false) String participantId) {
        return new Items<>(participants.all().stream()
                .filter(participant -> !participant.isExternal())
                .filter(participant -> blank(participantId) || participant.id().equals(participantId.strip()))
                .map(participant -> {
                    Optional<Statement> last = settlements.lastStatement(participant.id());
                    return new PositionView(
                            participant.id(),
                            participant.name(),
                            settlements.railPosition(participant.id()),
                            last.map(Statement::closingBalance).orElse(null),
                            last.map(Statement::sequence).orElse(null),
                            last.map(Statement::settlementDate).orElse(null));
                })
                .toList());
    }

    /** What is asked for each participant's next file. */
    @GetMapping("/requests")
    public Items<Request> requests() {
        return new Items<>(settlements.requests());
    }

    /**
     * Asks for the participant's next file so many lines of each kind of difference (0 to 50 each); all zero takes the
     * request back. The close that builds the file takes it.
     */
    @PutMapping("/requests/{participantId}")
    public Request request(@PathVariable String participantId, @RequestBody DifferencesRequest body) {
        Participant participant =
                participants.find(participantId.strip()).orElseThrow(RailProblems::participantNotFound);
        if (participant.isExternal()) {
            throw RailProblems.participantNotFound();
        }
        int omitted = count(body.omitted());
        int phantom = count(body.phantom());
        int altered = count(body.altered());
        int duplicate = count(body.duplicate());
        int late = count(body.late());
        if (omitted < 0 || phantom < 0 || altered < 0 || duplicate < 0 || late < 0) {
            throw CommonProblems.invalidRequest(List.of(new InvalidField(
                    "#", "Request", "Each kind of difference asks for 0 to " + MAX_PER_KIND + " lines.")));
        }
        Request request = new Request(participant.id(), omitted, phantom, altered, duplicate, late, clock.instant());
        settlements.setRequest(request);
        return settlements.requests().stream()
                .filter(found -> found.participantId().equals(participant.id()))
                .findFirst()
                .orElse(Request.none(participant.id()));
    }

    /** The differences put in the files of one participant, or of one file, or of all; newest file first. */
    @GetMapping("/differences")
    public Items<Difference> differences(
            @RequestParam(required = false) String participantId,
            @RequestParam(required = false) UUID fileId,
            @RequestParam(defaultValue = "200") int limit) {
        return new Items<>(
                settlements.differences(blank(participantId) ? null : participantId.strip(), fileId, limit(limit)));
    }

    @GetMapping("/faults")
    public Items<Fault> faults() {
        return new Items<>(settlements.faults());
    }

    /** Switches the mailbox's fault: off, for the next close (next) or until switched off (on). */
    @PutMapping("/faults/{kind}")
    public Fault setFault(@PathVariable String kind, @RequestBody FaultRequest body) {
        if (!SettlementDay.FAULTS.contains(kind)) {
            throw SettlementProblems.faultNotFound();
        }
        if (body.mode() == null || !List.of("off", "next", "on").contains(body.mode())) {
            throw CommonProblems.invalidRequest(
                    List.of(new InvalidField("#/mode", "Fault", "A fault's mode is off, next or on.")));
        }
        settlements.setFault(kind, body.mode(), clock.instant());
        return settlements.faults().stream()
                .filter(fault -> fault.kind().equals(kind))
                .findFirst()
                .orElseThrow();
    }

    private static int count(Integer value) {
        if (value == null) {
            return 0;
        }
        return value < 0 || value > MAX_PER_KIND ? -1 : value;
    }

    private static int limit(int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        return limit;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
