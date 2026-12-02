package com.iamcesarcuellar.ledger.simulator.web;

import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.problem.InvalidField;
import com.iamcesarcuellar.ledger.simulator.SimulatorProperties;
import com.iamcesarcuellar.ledger.simulator.messages.Signatures;
import com.iamcesarcuellar.ledger.simulator.rail.DirectoryKey;
import com.iamcesarcuellar.ledger.simulator.rail.DirectoryRepository;
import com.iamcesarcuellar.ledger.simulator.rail.Fault;
import com.iamcesarcuellar.ledger.simulator.rail.FaultRepository;
import com.iamcesarcuellar.ledger.simulator.rail.Participant;
import com.iamcesarcuellar.ledger.simulator.rail.ParticipantKeys;
import com.iamcesarcuellar.ledger.simulator.rail.ParticipantRepository;
import com.iamcesarcuellar.ledger.simulator.rail.PositionRepository;
import com.iamcesarcuellar.ledger.simulator.rail.RailProblems;
import com.iamcesarcuellar.ledger.simulator.rail.RailReturn;
import com.iamcesarcuellar.ledger.simulator.rail.ReturnRepository;
import com.iamcesarcuellar.ledger.simulator.rail.SimulatorViews;
import com.iamcesarcuellar.ledger.simulator.rail.Transfer;
import com.iamcesarcuellar.ledger.simulator.rail.TransferRepository;
import com.iamcesarcuellar.ledger.simulator.rail.TransferService;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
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
 * The simulator's own API, for the panel's Simulator section and for the demo data: enroll participants, look at
 * the directory and resolve a key, read a QR code, send a payment from the simulated external participant, look at
 * transfers, returns and positions, and switch the faults. It has no authentication: it is a tool for the local
 * stack only, reached on 127.0.0.1 and through the panel's own origin (ADR 34).
 */
@RestController
@RequestMapping("/api/v1")
public class AdminController {

    private static final int MAX_LIMIT = 200;

    /**
     * An enrollment of a ledger organization: its own reference, its name, where the rail delivers its messages, and the
     * key both sign their messages with (ADR 174), 32 bytes in URL-safe Base64 without padding.
     */
    public record EnrollmentRequest(String reference, String name, String deliveryUrl, String signingKey) {}

    /** A key to pay to: its type and value. */
    public record KeyRequest(String type, String value) {}

    /** A payment from the external participant, to a key or to a QR code's content; {@code amount} in minor units of COP. */
    public record PaymentRequest(
            KeyRequest key, String qr, Long amount, String payerName, String payerAccount, String endToEndId) {}

    public record QrRequest(String content) {}

    /** How a fault acts: off, for the next operation (next) or until switched off (on). */
    public record FaultRequest(String mode, Integer seconds, Integer copies) {}

    public record Items<T>(List<T> items) {}

    private final ParticipantRepository participants;
    private final DirectoryRepository directory;
    private final TransferRepository transfers;
    private final TransferService payments;
    private final ReturnRepository returns;
    private final PositionRepository positions;
    private final FaultRepository faults;
    private final SimulatorViews views;
    private final Clock clock;
    private final SimulatorProperties properties;
    private final ParticipantKeys keys;

    public AdminController(
            ParticipantKeys keys,
            ParticipantRepository participants,
            DirectoryRepository directory,
            TransferRepository transfers,
            TransferService payments,
            ReturnRepository returns,
            PositionRepository positions,
            FaultRepository faults,
            SimulatorViews views,
            Clock clock,
            SimulatorProperties properties) {
        this.keys = keys;
        this.participants = participants;
        this.directory = directory;
        this.transfers = transfers;
        this.payments = payments;
        this.returns = returns;
        this.positions = positions;
        this.faults = faults;
        this.views = views;
        this.clock = clock;
        this.properties = properties;
    }

    @GetMapping("/participants")
    public Items<Participant> participants() {
        return new Items<>(participants.all());
    }

    /**
     * Enrolls a ledger organization, once, with its key: the same reference with the same key answers 200 with the
     * participant it has, and with another key is refused, so that nobody takes over a participant by enrolling it
     * again (ADR 174). Its delivery address is on a host the rail delivers to (ADR 170): the simulator never calls an
     * address a request chose. The key is kept sealed and never shown back.
     */
    @PostMapping("/participants")
    public ResponseEntity<Participant> enroll(@RequestBody EnrollmentRequest body) {
        if (blank(body.reference())
                || blank(body.name())
                || blank(body.deliveryUrl())
                || body.reference().length() > 64
                || !body.deliveryUrl().matches("https?://[A-Za-z0-9.:-]+(/[A-Za-z0-9._~/-]*)?")
                || !properties.deliversTo(body.deliveryUrl().strip())
                || Signatures.keyBytes(body.signingKey()).isEmpty()) {
            throw CommonProblems.invalidRequest(List.of(new InvalidField(
                    "#",
                    "Enrollment",
                    "An enrollment carries a reference (up to 64 characters), a name, an http(s) delivery address on a"
                            + " host the rail delivers to, and a key of 32 bytes in URL-safe Base64.")));
        }
        String reference = body.reference().strip();
        boolean known = participants.all().stream().anyMatch(participant -> reference.equals(participant.reference()));
        Participant enrolled = known
                ? participants.all().stream()
                        .filter(participant -> reference.equals(participant.reference()))
                        .findFirst()
                        .orElseThrow()
                : participants.enroll(
                        reference,
                        shorten(body.name(), 140),
                        body.deliveryUrl().strip(),
                        keys.seal(reference, body.signingKey()));
        if (!keys.enrolledWith(reference, body.signingKey())) {
            throw CommonProblems.invalidRequest(List.of(new InvalidField(
                    "#/signingKey",
                    "Enrollment",
                    "The reference is enrolled with another key: an enrollment is repeated with the key it was made"
                            + " with.")));
        }
        return ResponseEntity.status(known ? HttpStatus.OK : HttpStatus.CREATED).body(enrolled);
    }

    /** The directory, newest first, with each holder's name masked as a payer sees it. */
    @GetMapping("/directory")
    public Items<SimulatorViews.KeyView> directory(
            @RequestParam(required = false) String participantId, @RequestParam(defaultValue = "100") int limit) {
        return new Items<>(directory.list(blank(participantId) ? null : participantId.strip(), limit(limit)).stream()
                .map(views::key)
                .toList());
    }

    /** What a payer sees before confirming: the participant, the account and the holder's masked name. */
    @GetMapping("/directory/resolve")
    public SimulatorViews.Resolution resolve(@RequestParam String type, @RequestParam String value) {
        DirectoryKey key = directory.active(type.strip(), value.strip()).orElseThrow(RailProblems::keyNotResolved);
        return views.resolution(key);
    }

    /** Reads a QR code's content and, when it names an active key, resolves it. */
    @PostMapping("/qr-codes/read")
    public SimulatorViews.QrView readQr(@RequestBody QrRequest body) {
        return views.qr(body.content());
    }

    /**
     * Sends a payment from the external participant. The rail answers at once with the transfer: rejected, when it
     * refuses the order on its own, or pending while it delivers it; ask for it again to see how it ends.
     */
    @PostMapping("/transfers")
    public ResponseEntity<SimulatorViews.TransferView> send(@RequestBody PaymentRequest body) {
        Transfer transfer = payments.send(new TransferService.Order(
                body.key() == null ? null : body.key().type(),
                body.key() == null ? null : body.key().value(),
                body.qr(),
                body.amount(),
                body.payerName(),
                body.payerAccount(),
                body.endToEndId()));
        return ResponseEntity.status(HttpStatus.CREATED).body(views.transfer(transfer));
    }

    /** Newest first; {@code before} is the acceptedAt of the last transfer of the previous page. */
    @GetMapping("/transfers")
    public Items<SimulatorViews.TransferView> transfers(
            @RequestParam(required = false) String participantId,
            @RequestParam(required = false) String before,
            @RequestParam(defaultValue = "50") int limit) {
        Instant until = null;
        if (!blank(before)) {
            try {
                until = Instant.parse(before.strip());
            } catch (DateTimeParseException malformed) {
                throw CommonProblems.invalidParameter("before", "The value of before is not an ISO 8601 instant.");
            }
        }
        return new Items<>(
                transfers.page(blank(participantId) ? null : participantId.strip(), until, limit(limit)).stream()
                        .map(views::transfer)
                        .toList());
    }

    @GetMapping("/transfers/{transferId}")
    public SimulatorViews.TransferView transfer(@PathVariable UUID transferId) {
        return views.transfer(transfers.find(transferId).orElseThrow(RailProblems::transferNotFound));
    }

    @GetMapping("/returns")
    public Items<RailReturn> returns(@RequestParam(defaultValue = "50") int limit) {
        return new Items<>(returns.latest(limit(limit)).stream()
                .map(found -> new RailReturn(
                        found.id(),
                        found.transferId(),
                        found.participantId(),
                        found.messageId(),
                        found.returnId(),
                        found.originalTransactionId(),
                        null,
                        found.amount(),
                        found.currency(),
                        found.reason(),
                        found.status(),
                        found.rejectionReason(),
                        found.faults(),
                        found.receivedAt()))
                .toList());
    }

    /** A participant's settled totals in one currency; {@code net} is received minus sent. */
    public record PositionView(
            String participantId, String participantName, String currency, long received, long sent, long net) {}

    /** Each participant's settled totals; its net position is received minus sent. */
    @GetMapping("/positions")
    public Items<PositionView> positions() {
        return new Items<>(positions.all().stream()
                .map(position -> new PositionView(
                        position.participantId(),
                        position.participantName(),
                        position.currency(),
                        position.received(),
                        position.sent(),
                        position.net()))
                .toList());
    }

    @GetMapping("/faults")
    public Items<Fault> faults() {
        return new Items<>(faults.all());
    }

    /** Switches a fault: off, for the next operation (next) or until switched off (on), with its seconds or copies. */
    @PutMapping("/faults/{kind}")
    public Fault setFault(@PathVariable String kind, @RequestBody FaultRequest body) {
        if (!Fault.KINDS.contains(kind)) {
            throw RailProblems.faultNotFound();
        }
        Fault current = faults.all().stream()
                .filter(fault -> fault.kind().equals(kind))
                .findFirst()
                .orElseThrow();
        String mode = body.mode() == null ? current.mode() : body.mode();
        int seconds = body.seconds() == null ? current.seconds() : body.seconds();
        int copies = body.copies() == null ? current.copies() : body.copies();
        if (!Fault.MODES.contains(mode) || seconds < 0 || seconds > 120 || copies < 2 || copies > 20) {
            throw CommonProblems.invalidRequest(List.of(new InvalidField(
                    "#",
                    "Fault",
                    "A fault's mode is off, next or on; its seconds go from 0 to 120 and its copies from 2 to 20.")));
        }
        faults.set(kind, mode, seconds, copies, clock.instant());
        return faults.all().stream()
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

    private static String shorten(String text, int length) {
        String stripped = text.strip();
        return stripped.length() <= length ? stripped : stripped.substring(0, length);
    }
}
