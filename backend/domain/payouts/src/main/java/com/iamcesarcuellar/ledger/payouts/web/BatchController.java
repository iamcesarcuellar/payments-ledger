package com.iamcesarcuellar.ledger.payouts.web;

import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.web.Downloads;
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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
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
    @Operation(
            summary = "Lists the organization's payout batches",
            description = "Reads the organization's payout batches, each with its count, its control sum, its file's"
                    + " details and how its sending to the simulated bank stands.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.PAYOUTS_VIEW)
    public BatchPageResponse list(
            ActiveOrganization active,
            @Parameter(
                            description =
                                    "Only the batches in this status. `closed`: cut, its file not yet acknowledged"
                                            + " by the simulated bank; `sent`: the simulated bank acknowledged its file; `answered`: every"
                                            + " payout in it has the simulated bank's answer.",
                            schema =
                                    @Schema(
                                            type = "string",
                                            allowableValues = {"closed", "sent", "answered"}))
                    @RequestParam(required = false)
                    String status,
            @Parameter(description = "The `nextCursor` of the previous page; left out for the first page.")
                    @RequestParam(required = false)
                    String cursor,
            @Parameter(description = "The page size, from 1 to 200; 50 when left out.")
                    @RequestParam(defaultValue = "50")
                    int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        BatchPage page = batches.list(active, status(status), PayoutCursor.decode(cursor), limit);
        return new BatchPageResponse(
                page.items().stream().map(BatchResponse::of).toList(), PayoutCursor.encode(page.nextAfter()));
    }

    /**
     * Closes the batch now: every payout requested so far goes into a batch (or several, of at most the batch size each),
     * in order of arrival. 201 with the batches made; 200 with none when no payout waited for a batch, or every one that
     * waited was cancelled or taken by another cut first.
     */
    @Operation(
            summary = "Cuts the requested payouts into batches now, before the scheduled cutoff",
            description = "Puts the organization's requested payouts, as the cut finds them, in order of arrival,"
                    + " into one batch, or into several of at most 500 payouts each unless configured otherwise. Each"
                    + " batch takes the organization's next number and a file built once, a pain.001.001.09 message"
                    + " that the ledger sends to the simulated bank afterwards; a payout requested after the cut"
                    + " reads them waits for the next cut. An organization that is not yet a participant of the"
                    + " simulated instant-payment rail is enrolled first, even when no payout waits. Answers 201 with"
                    + " the batches made, or 200 with an empty list when it made none: no payout waited, or each one"
                    + " was cancelled or taken by another cut meanwhile.")
    @ApiProblems({"rail-unavailable"})
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @PostMapping
    @RequiresPermission(Permission.PAYOUT_BATCHES_CLOSE)
    public ResponseEntity<BatchListResponse> closeNow(ActiveOrganization active) {
        List<Batch> made = batches.closeNow(active);
        return ResponseEntity.status(made.isEmpty() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(new BatchListResponse(made.stream().map(BatchResponse::of).toList()));
    }

    /** One batch with its payouts in the order of its file and the bank's files that answered them. */
    @Operation(
            summary = "Reads a payout batch with its payouts",
            description = "Reads one payout batch of the organization with its payouts, in the order of its file,"
                    + " and the files of the simulated bank that answered them. The payouts carry no answers of the"
                    + " simulated bank: read a payout on its own for them.")
    @ApiProblems({"payout-batch-not-found"})
    @GetMapping("/{batchId}")
    @RequiresPermission(Permission.PAYOUTS_VIEW)
    public BatchDetailResponse get(
            ActiveOrganization active, @Parameter(description = "The batch's identifier.") @PathVariable UUID batchId) {
        return BatchDetailResponse.of(batches.get(active, batchId));
    }

    /** The batch's file (a pain.001.001.09), the same bytes every time. */
    @Operation(
            summary = "Downloads a payout batch's file",
            description = "Answers the batch's file itself (application/xml), not JSON: the pain.001.001.09 message"
                    + " for the simulated bank, the same bytes every time, as an attachment saved under the file's"
                    + " `name`. The `Repr-Digest` header carries its SHA-256 in Base64. The file names each payout by"
                    + " its identifier without hyphens and carries its amount, the destination's bank code, account"
                    + " type and account number, and the holder's name and document, the numbers whole.")
    @ApiProblems({"payout-batch-not-found"})
    @ApiResponse(
            responseCode = "200",
            description = "OK",
            content = @Content(mediaType = "application/xml", schema = @Schema(type = "string")))
    @GetMapping("/{batchId}/file")
    @RequiresPermission(Permission.PAYOUT_BATCHES_CLOSE)
    public ResponseEntity<byte[]> file(
            ActiveOrganization active, @Parameter(description = "The batch's identifier.") @PathVariable UUID batchId) {
        Download download = batches.file(active, batchId);
        return ResponseEntity.ok()
                .headers(Downloads.headers(
                        MediaType.APPLICATION_XML, download.batch().fileName()))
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
