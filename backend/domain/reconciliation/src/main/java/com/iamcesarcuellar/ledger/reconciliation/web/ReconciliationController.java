package com.iamcesarcuellar.ledger.reconciliation.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.web.Downloads;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.reconciliation.DifferenceType;
import com.iamcesarcuellar.ledger.reconciliation.internal.DifferenceRepository.Filter;
import com.iamcesarcuellar.ledger.reconciliation.internal.MailboxService;
import com.iamcesarcuellar.ledger.reconciliation.internal.ProofService.Proof;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationQueries;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationQueries.DifferencePage;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationQueries.FilePage;
import com.iamcesarcuellar.ledger.reconciliation.internal.ResolutionService;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.SettlementFile;
import com.iamcesarcuellar.ledger.reconciliation.web.ReconciliationResponses.DifferenceDetailResponse;
import com.iamcesarcuellar.ledger.reconciliation.web.ReconciliationResponses.DifferencePageResponse;
import com.iamcesarcuellar.ledger.reconciliation.web.ReconciliationResponses.DifferenceResponse;
import com.iamcesarcuellar.ledger.reconciliation.web.ReconciliationResponses.FileDetailResponse;
import com.iamcesarcuellar.ledger.reconciliation.web.ReconciliationResponses.FilePageResponse;
import com.iamcesarcuellar.ledger.reconciliation.web.ReconciliationResponses.FileResponse;
import com.iamcesarcuellar.ledger.reconciliation.web.ReconciliationResponses.PollResponse;
import com.iamcesarcuellar.ledger.reconciliation.web.ReconciliationResponses.ProofResponse;
import com.iamcesarcuellar.ledger.reconciliation.web.ReconciliationResponses.ResolutionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.nio.ByteBuffer;
import java.time.Clock;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/**
 * The active organization's reconciliation against the rail's settlement files (ADR 88 to 99): the files with their
 * reconciliation and their content, the differences with both sides, the entry they would record and their history,
 * proposing an adjustment and deciding it (approve, reject, withdraw), the proof of balance, and reading the rail's
 * mailbox now. Every member sees and downloads (the files carry no personal data); owners, admins and operators propose,
 * withdraw and read the mailbox now; owners and admins approve and reject, never their own proposal. Proposing and
 * deciding carry an Idempotency-Key.
 */
@RestController
@RequestMapping("/api/v1/reconciliation")
public class ReconciliationController {

    private static final int MAX_LIMIT = 200;
    private static final Set<String> FILE_STATUSES = Set.of("waiting_previous", "validated", "rejected", "reconciled");

    /** A proposed adjustment: why, in a note of up to 500 characters that every member of the organization reads. */
    public record ProposeRequest(
            @Schema(
                    description = "Why the adjustment is proposed, which every member of the organization reads: up"
                            + " to 500 characters, counted as sent, not blank. The spaces around it are dropped.")
            @NotBlank
            @Size(max = 500)
            String note) {}

    /** An approval, with an optional note of up to 500 characters. */
    public record ApproveRequest(
            @Schema(
                    description = "A note on the approval, up to 500 characters, counted as sent. It may be left out,"
                            + " and a blank note is kept as none; the spaces around it are dropped.")
            @Size(max = 500)
            String note) {}

    /** A rejection, with its reason in a note of up to 500 characters. */
    public record RejectRequest(
            @Schema(
                    description = "Why the adjustment is rejected, up to 500 characters, counted as sent, not blank."
                            + " The spaces around it are dropped.")
            @NotBlank
            @Size(max = 500)
            String note) {}

    /** Withdrawing one's own proposal takes no field. */
    public record WithdrawRequest() {}

    private final ReconciliationQueries queries;
    private final ResolutionService resolutions;
    private final MailboxService mailbox;
    private final Idempotency idempotency;
    private final JsonMapper json;
    private final Clock clock;

    public ReconciliationController(
            ReconciliationQueries queries,
            ResolutionService resolutions,
            MailboxService mailbox,
            Idempotency idempotency,
            JsonMapper json,
            Clock clock) {
        this.queries = queries;
        this.resolutions = resolutions;
        this.mailbox = mailbox;
        this.idempotency = idempotency;
        this.json = json;
        this.clock = clock;
    }

    /** The organization's settlement files, newest first, paged by cursor; {@code status} filters them. */
    @Operation(
            summary = "Lists the organization's settlement files",
            description = "Reads the settlement files the ledger took from the organization's mailbox at the"
                    + " simulated instant-payment rail, newest first, rejected ones included: what each states,"
                    + " where it stands and, once it is reconciled, what its reconciliation left on it.")
    @ApiProblems({})
    @GetMapping("/settlement-files")
    @RequiresPermission(Permission.RECONCILIATION_VIEW)
    public FilePageResponse files(
            ActiveOrganization active,
            @Parameter(
                            description =
                                    "Only the files in this status. `waiting_previous`: it waits for a file with"
                                            + " the number before it that is not rejected and does not wait; `validated`: it passed its"
                                            + " checks, opening where that file closed or at zero for the first, and waits to be reconciled;"
                                            + " `rejected`: it could not be read or failed a check, as its `rejectionReason` says, is never"
                                            + " applied and leaves its number to another file; `reconciled`: compared with the ledger.",
                            schema =
                                    @Schema(
                                            type = "string",
                                            allowableValues = {"waiting_previous", "validated", "rejected", "reconciled"
                                            }))
                    @RequestParam(required = false)
                    String status,
            @Parameter(description = "The `nextCursor` of the previous page; left out for the first page.")
                    @RequestParam(required = false)
                    String cursor,
            @Parameter(description = "The page size, from 1 to 200; 50 when left out.")
                    @RequestParam(defaultValue = "50")
                    int limit) {
        String filter = blank(status) ? null : status.strip();
        if (filter != null && !FILE_STATUSES.contains(filter)) {
            throw CommonProblems.invalidParameter("status", "The value of status is not one of the documented codes.");
        }
        FilePage page = queries.files(active, filter, after(cursor), limit(limit));
        return new FilePageResponse(
                page.items().stream().map(file -> FileResponse.of(file, json)).toList(),
                page.nextAfter() == null ? null : encode(page.nextAfter()));
    }

    /** One file: its figures and photo, its lines with what became of them, its differences and its mailbox entries. */
    @Operation(
            summary = "Gets a settlement file with its lines, differences and mailbox entries",
            description = "Reads one settlement file of the organization with its lines and what reconciliation"
                    + " made of each, the differences found with it and the entries of the rail's mailbox that"
                    + " carried it.")
    @ApiProblems({"settlement-file-not-found"})
    @GetMapping("/settlement-files/{fileId}")
    @RequiresPermission(Permission.RECONCILIATION_VIEW)
    public FileDetailResponse file(
            ActiveOrganization active,
            @Parameter(description = "The settlement file's identifier.") @PathVariable UUID fileId) {
        return FileDetailResponse.of(queries.file(active, fileId), json);
    }

    /**
     * The file's bytes, the same every time, exactly as the rail published them (a camt.053.001.08); the
     * {@code Repr-Digest} header carries their SHA-256, the one the file keeps.
     */
    @Operation(
            summary = "Downloads the bytes of a settlement file",
            description = "Answers the file's bytes exactly as the ledger took them from the simulated"
                    + " instant-payment rail, the same on every request, as an `application/xml` attachment named"
                    + " after its number and settlement date, such as `settlement-file-000002-20261128.xml`, or"
                    + " after its identifier when it could not be read. They are a camt.053.001.08 statement,"
                    + " unless the file could not be read. The `Repr-Digest` header carries their SHA-256"
                    + " in Base64: the digest the file's `sha256` gives in hexadecimal.")
    @ApiProblems({"settlement-file-not-found"})
    @ApiResponse(
            responseCode = "200",
            description = "OK",
            content = @Content(mediaType = "application/xml", schema = @Schema(type = "string")))
    @GetMapping("/settlement-files/{fileId}/content")
    @RequiresPermission(Permission.RECONCILIATION_VIEW)
    public ResponseEntity<byte[]> content(
            ActiveOrganization active,
            @Parameter(description = "The settlement file's identifier.") @PathVariable UUID fileId) {
        Map.Entry<SettlementFile, byte[]> found = queries.content(active, fileId);
        SettlementFile file = found.getKey();
        String name = "settlement-file-"
                + (file.sequence() == null ? file.id().toString() : String.format("%06d", file.sequence()))
                + (file.settlementDate() == null
                        ? ""
                        : "-" + file.settlementDate().toString().replace("-", "")) + ".xml";
        return ResponseEntity.ok()
                .headers(Downloads.headers(MediaType.APPLICATION_XML, name))
                .header("Repr-Digest", "sha-256=:" + Base64.getEncoder().encodeToString(file.sha256()) + ":")
                .body(found.getValue());
    }

    /** The organization's differences, newest first, paged by cursor; {@code type}, {@code status} and {@code fileId} filter them. */
    @Operation(
            summary = "Lists the differences reconciliation found",
            description = "Reads the differences reconciliation found between the organization's rail clearing"
                    + " account (1100) and its settlement files, open and closed, newest first. The filters combine:"
                    + " a difference must match every filter given.")
    @ApiProblems({})
    @GetMapping("/differences")
    @RequiresPermission(Permission.RECONCILIATION_VIEW)
    public DifferencePageResponse differences(
            ActiveOrganization active,
            @Parameter(
                            description = "Only the differences of this type. `missing_in_ledger`: a line of a file"
                                    + " that no line of the ledger answers; `missing_in_rail`: a line of the ledger, recorded"
                                    + " before a file's cut, that no file carries and no reversal explains; `amount_mismatch`: the"
                                    + " same reference and direction on both sides, with another amount; `duplicate`: a line"
                                    + " of a file whose reference and direction an earlier line of a reconciled file carries;"
                                    + " `late`: what was missing arrived after its adjustment was approved, and its entry undoes"
                                    + " that adjustment.",
                            schema =
                                    @Schema(
                                            type = "string",
                                            allowableValues = {
                                                "missing_in_ledger",
                                                "missing_in_rail",
                                                "amount_mismatch",
                                                "duplicate",
                                                "late"
                                            }))
                    @RequestParam(required = false)
                    String type,
            @Parameter(
                            description =
                                    "Only the differences in this status. `open`: waiting to be resolved; `closed`:"
                                            + " resolved, as its `closedHow` says.",
                            schema =
                                    @Schema(
                                            type = "string",
                                            allowableValues = {"open", "closed"}))
                    @RequestParam(required = false)
                    String status,
            @Parameter(
                            description =
                                    "Only the differences found with this settlement file; a file the organization"
                                            + " does not have matches none.")
                    @RequestParam(required = false)
                    UUID fileId,
            @Parameter(description = "The `nextCursor` of the previous page; left out for the first page.")
                    @RequestParam(required = false)
                    String cursor,
            @Parameter(description = "The page size, from 1 to 200; 50 when left out.")
                    @RequestParam(defaultValue = "50")
                    int limit) {
        String typeFilter = blank(type) ? null : type.strip();
        if (typeFilter != null && DifferenceType.parse(typeFilter).isEmpty()) {
            throw CommonProblems.invalidParameter("type", "The value of type is not one of the documented codes.");
        }
        String statusFilter = blank(status) ? null : status.strip();
        if (statusFilter != null && !List.of("open", "closed").contains(statusFilter)) {
            throw CommonProblems.invalidParameter("status", "The value of status is open or closed.");
        }
        DifferencePage page =
                queries.differences(active, new Filter(typeFilter, statusFilter, fileId), after(cursor), limit(limit));
        return new DifferencePageResponse(
                page.items().stream().map(DifferenceResponse::of).toList(),
                page.nextAfter() == null ? null : encode(page.nextAfter()));
    }

    /** One difference: both sides, the entry it would record, the file it was found in, its adjustments and its history. */
    @Operation(
            summary = "Gets a difference with both sides, its entry and its history",
            description = "Reads one difference with the line of a file and the lines of the ledger that formed it,"
                    + " the adjusting entry its adjustment records, the file it was found with, the adjustments"
                    + " proposed for it and its history; for a late difference, also the difference it undoes.")
    @ApiProblems({"difference-not-found"})
    @GetMapping("/differences/{differenceId}")
    @RequiresPermission(Permission.RECONCILIATION_VIEW)
    public DifferenceDetailResponse difference(
            ActiveOrganization active,
            @Parameter(description = "The difference's identifier.") @PathVariable UUID differenceId) {
        return DifferenceDetailResponse.of(queries.difference(active, differenceId), json);
    }

    /**
     * Proposes the difference's adjusting entry, whose accounts and amount the difference fixes, with a note: 201 with the
     * proposal, pending until another member decides it. A closed difference is 409 difference-not-open; one with a
     * pending proposal is 409 adjustment-pending.
     */
    @Operation(
            summary = "Proposes the adjusting entry of a difference",
            description = "Proposes the difference's adjusting entry, with a note, for another member to approve or"
                    + " reject. Nobody chooses its accounts or its amount: the difference fixes them, as the"
                    + " difference's `entry` shows. Only an open difference without a pending adjustment takes one,"
                    + " and nothing is recorded in the ledger until the adjustment is approved. Answers 201 with the"
                    + " pending adjustment, and its address in the `Location` header.")
    @ApiProblems({"difference-not-found", "difference-not-open", "adjustment-pending"})
    @ApiResponse(
            responseCode = "201",
            description = "Created",
            useReturnTypeSchema = true,
            headers = @Header(name = "Location", description = "The path the created resource is read at."))
    @PostMapping("/differences/{differenceId}/adjustments")
    @RequiresPermission(Permission.RECONCILIATION_RESOLVE)
    public ResponseEntity<ResolutionResponse> propose(
            ActiveOrganization active,
            @Parameter(description = "The difference's identifier.") @PathVariable UUID differenceId,
            @IdempotencyKey.Required IdempotencyKey idempotencyKey,
            @Valid @RequestBody ProposeRequest body) {
        active.require(Permission.RECONCILIATION_RESOLVE);
        return idempotency.execute(
                idempotencyKey, IdempotencyScope.organization(active.organizationId()), active.actorId(), () -> {
                    ResolutionResponse created = ResolutionResponse.of(resolutions.propose(
                            active, differenceId, body.note().strip()));
                    return ResponseEntity.created(URI.create("/api/v1/reconciliation/adjustments/" + created.id()))
                            .body(created);
                });
    }

    /** One proposed adjustment, with the difference it resolves; an adjusting entry names it as its origin. */
    @Operation(
            summary = "Gets a proposed adjustment",
            description = "Reads one adjustment of the organization's reconciliation, whatever its status: the"
                    + " difference it resolves, its accounts and amount, its proposal and its decision. Once it is"
                    + " approved, it names the journal entry it recorded, whose origin is the adjustment.")
    @ApiProblems({"adjustment-not-found"})
    @GetMapping("/adjustments/{adjustmentId}")
    @RequiresPermission(Permission.RECONCILIATION_VIEW)
    public ResolutionResponse resolution(
            ActiveOrganization active,
            @Parameter(description = "The adjustment's identifier.") @PathVariable UUID adjustmentId) {
        return ResolutionResponse.of(queries.resolution(active, adjustmentId));
    }

    /**
     * Approves another member's proposal: its adjusting entry is recorded in the same transaction and the difference
     * closes. Whoever proposed it gets 403 own-proposal; a decided proposal is 409 adjustment-not-pending.
     */
    @Operation(
            summary = "Approves a proposed adjustment and records its entry",
            description = "Approves a pending adjustment: its adjusting entry is recorded in the ledger in the same"
                    + " transaction, and the difference closes as `adjusted`. Whoever proposed it, or created"
                    + " the API token that proposed it, cannot approve it. If the ledger refuses the entry,"
                    + " nothing is approved.")
    @ApiProblems({"adjustment-not-found", "adjustment-not-pending", "own-proposal", "amount-out-of-range"})
    @PostMapping("/adjustments/{adjustmentId}/approve")
    @RequiresPermission(Permission.RECONCILIATION_APPROVE)
    public ResponseEntity<ResolutionResponse> approve(
            ActiveOrganization active,
            @Parameter(description = "The adjustment's identifier.") @PathVariable UUID adjustmentId,
            @IdempotencyKey.Required IdempotencyKey idempotencyKey,
            @Valid @RequestBody ApproveRequest body) {
        active.require(Permission.RECONCILIATION_APPROVE);
        return idempotency.execute(
                idempotencyKey,
                IdempotencyScope.organization(active.organizationId()),
                active.actorId(),
                () -> ResponseEntity.ok(
                        ResolutionResponse.of(resolutions.approve(active, adjustmentId, note(body.note())))));
    }

    /** Rejects another member's proposal, with a note: the difference stays open and takes another proposal. */
    @Operation(
            summary = "Rejects a proposed adjustment",
            description = "Rejects a pending adjustment, with a note: nothing is recorded in the ledger, and the"
                    + " difference stays open and takes another proposal. Whoever proposed it, or created the API"
                    + " token that proposed it, cannot reject it.")
    @ApiProblems({"adjustment-not-found", "adjustment-not-pending", "own-proposal"})
    @PostMapping("/adjustments/{adjustmentId}/reject")
    @RequiresPermission(Permission.RECONCILIATION_APPROVE)
    public ResponseEntity<ResolutionResponse> reject(
            ActiveOrganization active,
            @Parameter(description = "The adjustment's identifier.") @PathVariable UUID adjustmentId,
            @IdempotencyKey.Required IdempotencyKey idempotencyKey,
            @Valid @RequestBody RejectRequest body) {
        active.require(Permission.RECONCILIATION_APPROVE);
        return idempotency.execute(
                idempotencyKey,
                IdempotencyScope.organization(active.organizationId()),
                active.actorId(),
                () -> ResponseEntity.ok(ResolutionResponse.of(
                        resolutions.reject(active, adjustmentId, body.note().strip()))));
    }

    /** Withdraws one's own proposal: the difference stays open. Another member gets 403 not-the-proposer. */
    @Operation(
            summary = "Withdraws a proposed adjustment",
            description = "Withdraws a pending adjustment; only the member or the API token that proposed it may."
                    + " Nothing is recorded in the ledger, and the difference stays open and takes another proposal."
                    + " The body may be left out.")
    @ApiProblems({"adjustment-not-found", "adjustment-not-pending", "not-the-proposer"})
    @PostMapping("/adjustments/{adjustmentId}/withdraw")
    @RequiresPermission(Permission.RECONCILIATION_RESOLVE)
    public ResponseEntity<ResolutionResponse> withdraw(
            ActiveOrganization active,
            @Parameter(description = "The adjustment's identifier.") @PathVariable UUID adjustmentId,
            @IdempotencyKey.Required IdempotencyKey idempotencyKey,
            @RequestBody(required = false) WithdrawRequest body) {
        active.require(Permission.RECONCILIATION_RESOLVE);
        return idempotency.execute(
                idempotencyKey,
                IdempotencyScope.organization(active.organizationId()),
                active.actorId(),
                () -> ResponseEntity.ok(ResolutionResponse.of(resolutions.withdraw(active, adjustmentId))));
    }

    /**
     * The proof of balance now: the clearing account's balance in the ledger against the last reconciled file's closing
     * balance, plus what is in transit, minus the open differences; {@code unexplained} must be zero.
     */
    @Operation(
            summary = "Reads the proof of balance of the rail clearing account",
            description = "Reads, in one snapshot, the balance of the rail clearing account (1100) in the ledger now"
                    + " and checks it against the last reconciled settlement file: its closing balance, plus"
                    + " what is in transit, minus what the open differences add up to. What the equality"
                    + " leaves over is `unexplained`. Before any file is reconciled, the whole balance counts"
                    + " as in transit, also before the ledger first reads the organization's mailbox at the rail.")
    @ApiProblems({})
    @GetMapping("/proof")
    @RequiresPermission(Permission.RECONCILIATION_VIEW)
    public ProofResponse proof(ActiveOrganization active) {
        return queries.proof(active)
                .map(ProofResponse::of)
                .orElseGet(() -> ProofResponse.of(new Proof(false, null, 0, 0, 0, 0, 0, 0, clock.instant())));
    }

    /**
     * Reads the organization's mailbox at the rail now, outside any transaction while the rail answers; the worker
     * reconciles what it keeps on its next run. 409 not-a-rail-participant when the organization is no participant yet;
     * 503 rail-unavailable when the rail does not answer.
     */
    @Operation(
            summary = "Reads the organization's mailbox at the rail now",
            description = "Asks the simulated instant-payment rail for the entries of the organization's mailbox"
                    + " after the last one taken, up to a number the server sets (50 unless configured otherwise),"
                    + " and keeps each new settlement file whole, with its lines, once; no transaction is held"
                    + " while the rail answers. A file that fails a check is kept rejected, one that cannot follow"
                    + " the file before it yet waits, the same message with the same content changes nothing, and a"
                    + " message or number kept already with other content is refused, a rejected file's number apart."
                    + " `entries` counts every entry the rail answered, also those a read running at the same time"
                    + " took first, and one whose download failed or did not match its SHA-256, with those after"
                    + " it, so only `stored`, `repeated`, `conflicts` and `rejected` say what this read did."
                    + " `rejected` counts the files this read kept rejected, not a waiting file rejected when the one"
                    + " before it arrives. The worker reconciles the validated files in order, and reads every"
                    + " mailbox, on its own.")
    @ApiProblems({"not-a-rail-participant", "rail-unavailable"})
    @PostMapping("/mailbox/read")
    @RequiresPermission(Permission.RECONCILIATION_RESOLVE)
    public PollResponse read(ActiveOrganization active) {
        active.require(Permission.RECONCILIATION_RESOLVE);
        MailboxService.Poll poll = mailbox.pollNow(active.organizationId());
        if (!poll.answered()) {
            throw com.iamcesarcuellar.ledger.payments.PaymentsProblems.railUnavailable();
        }
        return PollResponse.of(poll);
    }

    private static String note(String note) {
        return note == null || note.isBlank() ? null : note.strip();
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

    private static UUID after(String cursor) {
        if (blank(cursor)) {
            return null;
        }
        byte[] bytes;
        try {
            bytes = Base64.getUrlDecoder().decode(cursor.strip());
        } catch (IllegalArgumentException malformed) {
            bytes = new byte[0];
        }
        if (bytes.length != 16) {
            throw CommonProblems.invalidParameter(
                    "cursor", "The cursor is not valid: pass the nextCursor of a previous page.");
        }
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        return new UUID(buffer.getLong(), buffer.getLong());
    }

    private static String encode(UUID id) {
        ByteBuffer bytes = ByteBuffer.allocate(16);
        bytes.putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.array());
    }
}
