package com.iamcesarcuellar.ledger.reconciliation.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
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
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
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
    public record ProposeRequest(@NotBlank @Size(max = 500) String note) {}

    /** An approval, with an optional note of up to 500 characters. */
    public record ApproveRequest(@Size(max = 500) String note) {}

    /** A rejection, with its reason in a note of up to 500 characters. */
    public record RejectRequest(@NotBlank @Size(max = 500) String note) {}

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
    @GetMapping("/settlement-files")
    @RequiresPermission(Permission.RECONCILIATION_VIEW)
    public FilePageResponse files(
            ActiveOrganization active,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit) {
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
    @GetMapping("/settlement-files/{fileId}")
    @RequiresPermission(Permission.RECONCILIATION_VIEW)
    public FileDetailResponse file(ActiveOrganization active, @PathVariable UUID fileId) {
        return FileDetailResponse.of(queries.file(active, fileId), json);
    }

    /**
     * The file's bytes, the same every time, exactly as the rail published them (a camt.053.001.08); the
     * {@code Repr-Digest} header carries their SHA-256, the one the file keeps.
     */
    @GetMapping("/settlement-files/{fileId}/content")
    @RequiresPermission(Permission.RECONCILIATION_VIEW)
    public ResponseEntity<byte[]> content(ActiveOrganization active, @PathVariable UUID fileId) {
        Map.Entry<SettlementFile, byte[]> found = queries.content(active, fileId);
        SettlementFile file = found.getKey();
        String name = "settlement-file-"
                + (file.sequence() == null ? file.id().toString() : String.format("%06d", file.sequence()))
                + (file.settlementDate() == null
                        ? ""
                        : "-" + file.settlementDate().toString().replace("-", "")) + ".xml";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_XML)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(name).build().toString())
                .header("Repr-Digest", "sha-256=:" + Base64.getEncoder().encodeToString(file.sha256()) + ":")
                .body(found.getValue());
    }

    /** The organization's differences, newest first, paged by cursor; {@code type}, {@code status} and {@code fileId} filter them. */
    @GetMapping("/differences")
    @RequiresPermission(Permission.RECONCILIATION_VIEW)
    public DifferencePageResponse differences(
            ActiveOrganization active,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID fileId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit) {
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
    @GetMapping("/differences/{differenceId}")
    @RequiresPermission(Permission.RECONCILIATION_VIEW)
    public DifferenceDetailResponse difference(ActiveOrganization active, @PathVariable UUID differenceId) {
        return DifferenceDetailResponse.of(queries.difference(active, differenceId), json);
    }

    /**
     * Proposes the difference's adjusting entry, whose accounts and amount the difference fixes, with a note: 201 with the
     * proposal, pending until another member decides it. A closed difference is 409 difference-not-open; one with a
     * pending proposal is 409 adjustment-pending.
     */
    @PostMapping("/differences/{differenceId}/adjustments")
    @RequiresPermission(Permission.RECONCILIATION_RESOLVE)
    public ResponseEntity<ResolutionResponse> propose(
            ActiveOrganization active,
            @PathVariable UUID differenceId,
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
    @GetMapping("/adjustments/{adjustmentId}")
    @RequiresPermission(Permission.RECONCILIATION_VIEW)
    public ResolutionResponse resolution(ActiveOrganization active, @PathVariable UUID adjustmentId) {
        return ResolutionResponse.of(queries.resolution(active, adjustmentId));
    }

    /**
     * Approves another member's proposal: its adjusting entry is recorded in the same transaction and the difference
     * closes. Whoever proposed it gets 403 own-proposal; a decided proposal is 409 adjustment-not-pending.
     */
    @PostMapping("/adjustments/{adjustmentId}/approve")
    @RequiresPermission(Permission.RECONCILIATION_APPROVE)
    public ResponseEntity<ResolutionResponse> approve(
            ActiveOrganization active,
            @PathVariable UUID adjustmentId,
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
    @PostMapping("/adjustments/{adjustmentId}/reject")
    @RequiresPermission(Permission.RECONCILIATION_APPROVE)
    public ResponseEntity<ResolutionResponse> reject(
            ActiveOrganization active,
            @PathVariable UUID adjustmentId,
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
    @PostMapping("/adjustments/{adjustmentId}/withdraw")
    @RequiresPermission(Permission.RECONCILIATION_RESOLVE)
    public ResponseEntity<ResolutionResponse> withdraw(
            ActiveOrganization active,
            @PathVariable UUID adjustmentId,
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
    @GetMapping("/proof")
    @RequiresPermission(Permission.RECONCILIATION_VIEW)
    public ProofResponse proof(ActiveOrganization active) {
        return queries.proof(active)
                .map(ProofResponse::of)
                .orElseGet(() -> ProofResponse.of(new Proof(false, null, 0, 0, 0, 0, 0, 0, clock.instant())));
    }

    /**
     * Reads the organization's mailbox at the rail now, outside any transaction while the rail answers; the worker
     * reconciles what it keeps within seconds. 409 not-a-rail-participant when the organization is no participant yet;
     * 503 rail-unavailable when the rail does not answer.
     */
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
