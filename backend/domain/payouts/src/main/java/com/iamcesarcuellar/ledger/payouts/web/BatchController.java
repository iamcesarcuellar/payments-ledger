package com.iamcesarcuellar.ledger.payouts.web;

import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.payouts.BatchStatus;
import com.iamcesarcuellar.ledger.payouts.internal.Batch;
import com.iamcesarcuellar.ledger.payouts.internal.BatchService;
import com.iamcesarcuellar.ledger.payouts.internal.BatchService.BatchPage;
import com.iamcesarcuellar.ledger.payouts.internal.BatchService.Download;
import com.iamcesarcuellar.ledger.payouts.web.PayoutsResponses.BatchDetailResponse;
import com.iamcesarcuellar.ledger.payouts.web.PayoutsResponses.BatchListResponse;
import com.iamcesarcuellar.ledger.payouts.web.PayoutsResponses.BatchPageResponse;
import com.iamcesarcuellar.ledger.payouts.web.PayoutsResponses.BatchResponse;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Payout batches of the active organization. The worker cuts them at the scheduled cutoff; a member may close the batch
 * at once. A batch's file is built once and never changes: downloading it always gives the same bytes, and the
 * {@code Repr-Digest} header carries its SHA-256.
 */
@RestController
@RequestMapping("/api/v1/payouts/batches")
public class BatchController {

    private static final int MAX_LIMIT = 200;

    private final BatchService batches;

    public BatchController(BatchService batches) {
        this.batches = batches;
    }

    /** Newest first, paged by cursor; {@code status} filters by closed, sent or answered. */
    @GetMapping
    @RequiresPermission(Permission.PAYOUTS_VIEW)
    public BatchPageResponse list(
            ActiveOrganization active,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        BatchPage page = batches.list(active, status(status), PayoutCursor.decode(cursor), limit);
        return new BatchPageResponse(
                page.items().stream().map(BatchResponse::of).toList(), PayoutCursor.encode(page.nextAfter()));
    }

    /**
     * Closes the batch now: every payout requested so far goes into a batch (or several, of at most the batch size each),
     * in order of arrival. 201 with the batches made; 200 with none when no payout waited for a batch.
     */
    @PostMapping
    @RequiresPermission(Permission.PAYOUT_BATCHES_CLOSE)
    public ResponseEntity<BatchListResponse> closeNow(ActiveOrganization active) {
        List<Batch> made = batches.closeNow(active);
        return ResponseEntity.status(made.isEmpty() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(new BatchListResponse(made.stream().map(BatchResponse::of).toList()));
    }

    /** One batch with its payouts in the order of its file and the bank's files that answered them. */
    @GetMapping("/{batchId}")
    @RequiresPermission(Permission.PAYOUTS_VIEW)
    public BatchDetailResponse get(ActiveOrganization active, @PathVariable UUID batchId) {
        return BatchDetailResponse.of(batches.get(active, batchId));
    }

    /** The batch's file (a pain.001.001.09), the same bytes every time. */
    @GetMapping("/{batchId}/file")
    @RequiresPermission(Permission.PAYOUT_BATCHES_CLOSE)
    public ResponseEntity<byte[]> file(ActiveOrganization active, @PathVariable UUID batchId) {
        Download download = batches.file(active, batchId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_XML)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(download.batch().fileName())
                                .build()
                                .toString())
                .header(
                        "Repr-Digest",
                        "sha-256=:"
                                + Base64.getEncoder()
                                        .encodeToString(download.batch().fileSha256()) + ":")
                .body(download.content());
    }

    private static BatchStatus status(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return BatchStatus.fromCode(value.strip());
        } catch (IllegalArgumentException unknown) {
            throw CommonProblems.invalidParameter("status", "The value of status is not one of the documented codes.");
        }
    }
}
