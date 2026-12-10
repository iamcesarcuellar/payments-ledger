package com.iamcesarcuellar.ledger.reconciliation;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/** The problems of reconciliation. Each slug is documented in docs/api/problems.md. */
public final class ReconciliationProblems {

    public static final String FILE_NOT_FOUND = "settlement-file-not-found";
    public static final String DIFFERENCE_NOT_FOUND = "difference-not-found";
    public static final String RESOLUTION_NOT_FOUND = "adjustment-not-found";
    public static final String NOT_A_RAIL_PARTICIPANT = "not-a-rail-participant";
    public static final String DIFFERENCE_NOT_OPEN = "difference-not-open";
    public static final String RESOLUTION_PENDING = "adjustment-pending";
    public static final String RESOLUTION_NOT_PENDING = "adjustment-not-pending";
    public static final String OWN_PROPOSAL = "own-proposal";
    public static final String NOT_THE_PROPOSER = "not-the-proposer";

    private ReconciliationProblems() {}

    public static ApiProblem fileNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                FILE_NOT_FOUND,
                "Settlement file not found",
                "The organization has no settlement file with that identifier.");
    }

    public static ApiProblem differenceNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                DIFFERENCE_NOT_FOUND,
                "Difference not found",
                "The organization's reconciliation has no difference with that identifier.");
    }

    public static ApiProblem resolutionNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                RESOLUTION_NOT_FOUND,
                "Adjustment not found",
                "The organization's reconciliation has no proposed adjustment with that identifier.");
    }

    public static ApiProblem notARailParticipant() {
        return new ApiProblem(
                HttpStatus.CONFLICT,
                NOT_A_RAIL_PARTICIPANT,
                "Not a participant of the rail",
                "The organization is not a participant of the rail yet, so the rail has no settlement file for it: it becomes "
                        + "one the first time it works with the rail, such as when it registers a payment key or uses "
                        + "payouts.");
    }

    public static ApiProblem differenceNotOpen(UUID differenceId, String closedHow) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        DIFFERENCE_NOT_OPEN,
                        "Difference closed",
                        "The difference is closed already; only an open difference takes a proposed adjustment.")
                .with("differenceId", differenceId)
                .with("closedHow", closedHow);
    }

    public static ApiProblem resolutionPending(UUID differenceId, UUID resolutionId) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        RESOLUTION_PENDING,
                        "Adjustment already proposed",
                        "The difference has a proposed adjustment waiting for its decision; it takes another once that one is "
                                + "rejected or withdrawn.")
                .with("differenceId", differenceId)
                .with("adjustmentId", resolutionId);
    }

    public static ApiProblem resolutionNotPending(UUID resolutionId, String status) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        RESOLUTION_NOT_PENDING,
                        "Adjustment decided",
                        "The proposed adjustment was approved, rejected, withdrawn or cancelled already.")
                .with("adjustmentId", resolutionId)
                .with("adjustmentStatus", status);
    }

    public static ApiProblem ownProposal(UUID resolutionId) {
        return new ApiProblem(
                        HttpStatus.FORBIDDEN,
                        OWN_PROPOSAL,
                        "Own proposal",
                        "Whoever proposed an adjustment does not approve or reject it: another member with the permission to "
                                + "approve does.")
                .with("adjustmentId", resolutionId);
    }

    public static ApiProblem notTheProposer(UUID resolutionId) {
        return new ApiProblem(
                        HttpStatus.FORBIDDEN,
                        NOT_THE_PROPOSER,
                        "Not the proposer",
                        "Only whoever proposed an adjustment withdraws it.")
                .with("adjustmentId", resolutionId);
    }
}
