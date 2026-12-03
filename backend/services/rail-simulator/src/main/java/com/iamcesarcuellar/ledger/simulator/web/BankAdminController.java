package com.iamcesarcuellar.ledger.simulator.web;

import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.problem.InvalidField;
import com.iamcesarcuellar.ledger.common.web.Downloads;
import com.iamcesarcuellar.ledger.simulator.bank.BankDay;
import com.iamcesarcuellar.ledger.simulator.bank.BankDesk;
import com.iamcesarcuellar.ledger.simulator.bank.BankProblems;
import com.iamcesarcuellar.ledger.simulator.bank.BankRepository;
import com.iamcesarcuellar.ledger.simulator.rail.Participant;
import com.iamcesarcuellar.ledger.simulator.rail.ParticipantRepository;
import com.iamcesarcuellar.ledger.simulator.rail.RailProblems;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The simulated bank's own API, for the panel's Simulator section and for the demo data: its business date and closing
 * the day, its clients' accounts with their balances, deposits, the files it received and published, its batches, its
 * directory and its faults. Like the rail's, it has no authentication: it is a tool for the local stack only, reached on
 * 127.0.0.1 and through the panel's own origin (ADR 34, 67). So it shows people's documents and accounts masked, and
 * serves only the files it published: a batch file it received is whole in the ledger alone, with its permission (ADR
 * 180).
 */
@RestController
@RequestMapping("/api/v1/bank")
public class BankAdminController {

    private static final int MAX_LIMIT = 200;

    /** The bank's business date and its latest close. */
    public record BankView(LocalDate businessDate, BankRepository.DayClose lastClose) {}

    /** A deposit into a client's account; {@code amount} in minor units of COP, {@code reference} used once per account. */
    public record DepositRequest(String participantId, Long amount, String reference) {}

    /** A fault's mode: off, for the next batch (next) or until switched off (on). */
    public record FaultRequest(String mode) {}

    /** A file as the panel lists it, with its SHA-256 in hexadecimal. */
    public record FileView(
            UUID id,
            String participantId,
            String direction,
            String type,
            String messageId,
            String sha256,
            int size,
            LocalDate businessDate,
            Instant createdAt,
            UUID batchId,
            Long sequence,
            Instant publishedAt,
            LocalDate publishOn,
            boolean withheld,
            List<String> faults) {

        static FileView of(BankRepository.File file) {
            return new FileView(
                    file.id(),
                    file.participantId(),
                    file.direction(),
                    file.fileType(),
                    file.messageId(),
                    HexFormat.of().formatHex(file.sha256()),
                    file.size(),
                    file.businessDate(),
                    file.createdAt(),
                    file.batchId(),
                    file.sequence(),
                    file.publishedAt(),
                    file.publishOn(),
                    file.withheld(),
                    file.faults());
        }
    }

    /** A batch with its transactions as the bank decided them. */
    public record BatchView(BankRepository.Batch batch, List<BankRepository.Transaction> transactions) {}

    public record Items<T>(List<T> items) {}

    private final BankRepository bank;
    private final BankDesk desk;
    private final BankDay day;
    private final ParticipantRepository participants;
    private final Clock clock;

    public BankAdminController(
            BankRepository bank, BankDesk desk, BankDay day, ParticipantRepository participants, Clock clock) {
        this.bank = bank;
        this.desk = desk;
        this.day = day;
        this.participants = participants;
        this.clock = clock;
    }

    @GetMapping
    public BankView bank() {
        List<BankRepository.DayClose> closes = bank.closes(1);
        return new BankView(bank.businessDate(), closes.isEmpty() ? null : closes.getFirst());
    }

    /** Closes the business day: decides the day's batches, returns what is due, publishes the files and moves the date. */
    @PostMapping("/day-closes")
    public ResponseEntity<BankRepository.DayClose> closeDay() {
        return ResponseEntity.status(HttpStatus.CREATED).body(day.close());
    }

    @GetMapping("/day-closes")
    public Items<BankRepository.DayClose> closes(@RequestParam(defaultValue = "20") int limit) {
        return new Items<>(bank.closes(limit(limit)));
    }

    @GetMapping("/banks")
    public Items<BankRepository.DestinationBank> banks() {
        return new Items<>(bank.directory());
    }

    @GetMapping("/accounts")
    public Items<BankRepository.Account> accounts() {
        return new Items<>(bank.accounts());
    }

    /** A client's account; a ledger participant without one yet is 404 until its first deposit or batch. */
    @GetMapping("/accounts/{participantId}")
    public BankRepository.Account account(@PathVariable String participantId) {
        return bank.account(participantId).orElseThrow(BankProblems::accountNotFound);
    }

    /**
     * Deposits into a ledger participant's account, opening it the first time: 201 with the deposit; the same reference
     * and amount again answer 200 with the same deposit; the same reference with another amount is 409.
     */
    @PostMapping("/deposits")
    public ResponseEntity<BankRepository.Deposit> deposit(@RequestBody DepositRequest body) {
        if (body.participantId() == null
                || body.amount() == null
                || body.amount() < 1
                || body.amount() > 999_999_999_999_999L
                || body.reference() == null
                || body.reference().isBlank()
                || body.reference().strip().length() > 64) {
            throw CommonProblems.invalidRequest(
                    List.of(
                            new InvalidField(
                                    "#",
                                    "Deposit",
                                    "A deposit names a participant, an amount from 1 minor unit and a reference of up to 64 characters.")));
        }
        Participant participant =
                participants.find(body.participantId().strip()).orElseThrow(RailProblems::participantNotFound);
        if (participant.isExternal()) {
            throw BankProblems.accountNotFound();
        }
        BankDesk.DepositResult result =
                desk.deposit(participant.id(), body.reference().strip(), body.amount());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(result.deposit());
    }

    @GetMapping("/deposits")
    public Items<BankRepository.Deposit> deposits(
            @RequestParam(required = false) String participantId, @RequestParam(defaultValue = "50") int limit) {
        return new Items<>(bank.deposits(blank(participantId) ? null : participantId.strip(), limit(limit)));
    }

    /** Every file received and published, newest first, of one participant or of all. */
    @GetMapping("/files")
    public Items<FileView> files(
            @RequestParam(required = false) String participantId, @RequestParam(defaultValue = "50") int limit) {
        return new Items<>(bank.files(blank(participantId) ? null : participantId.strip(), limit(limit)).stream()
                .map(FileView::of)
                .toList());
    }

    /**
     * A published file's bytes, the same as when they were written. A batch file the bank received carries holders'
     * documents and accounts: it is answered as no file of this console, and its whole copy is the ledger's.
     */
    @GetMapping("/files/{fileId}/content")
    public ResponseEntity<byte[]> content(@PathVariable UUID fileId) {
        BankRepository.File file = bank.file(fileId)
                .filter(found -> "published".equals(found.direction()))
                .orElseThrow(BankProblems::fileNotFound);
        byte[] content = bank.content(fileId).orElseThrow(BankProblems::fileNotFound);
        return ResponseEntity.ok()
                .headers(
                        Downloads.headers(MediaType.APPLICATION_XML, file.fileType() + "-" + file.messageId() + ".xml"))
                .body(content);
    }

    @GetMapping("/batches")
    public Items<BankRepository.Batch> batches(
            @RequestParam(required = false) String participantId, @RequestParam(defaultValue = "50") int limit) {
        return new Items<>(bank.batches(blank(participantId) ? null : participantId.strip(), limit(limit)));
    }

    @GetMapping("/batches/{batchId}")
    public BatchView batch(@PathVariable UUID batchId) {
        BankRepository.Batch batch = bank.batch(batchId).orElseThrow(BankProblems::batchNotFound);
        return new BatchView(
                batch,
                bank.transactionsOf(batchId).stream()
                        .map(BankRepository.Transaction::masked)
                        .toList());
    }

    @GetMapping("/faults")
    public Items<BankRepository.Fault> faults() {
        return new Items<>(bank.faults());
    }

    /** Switches a fault: off, for the next batch (next) or until switched off (on). */
    @PutMapping("/faults/{kind}")
    public BankRepository.Fault setFault(@PathVariable String kind, @RequestBody FaultRequest body) {
        if (!BankDay.FAULTS.contains(kind)) {
            throw BankProblems.faultNotFound();
        }
        if (body.mode() == null || !List.of("off", "next", "on").contains(body.mode())) {
            throw CommonProblems.invalidRequest(
                    List.of(new InvalidField("#/mode", "Fault", "A fault's mode is off, next or on.")));
        }
        bank.setFault(kind, body.mode(), clock.instant());
        return bank.faults().stream()
                .filter(fault -> fault.kind().equals(kind))
                .findFirst()
                .orElseThrow();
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
