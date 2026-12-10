package com.iamcesarcuellar.ledger.api.invariants;

import com.iamcesarcuellar.ledger.common.invariants.Invariant;
import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator;
import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator.Attempt;
import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator.Busy;
import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator.Done;
import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator.StillRunning;
import com.iamcesarcuellar.ledger.common.invariants.InvariantFailure;
import com.iamcesarcuellar.ledger.common.invariants.InvariantResult;
import com.iamcesarcuellar.ledger.common.invariants.InvariantSettings;
import com.iamcesarcuellar.ledger.common.invariants.InvariantStatus;
import com.iamcesarcuellar.ledger.common.invariants.InvariantStore;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The invariants of the active organization (ADR 115): checks the product makes on its own data, each with its last result
 * and the numbers it compared, and the history of their failures. They detect an inconsistency; they neither prevent nor
 * repair it. Every role reads them; owners, admins and a token with {@code invariants.evaluate} evaluate now, waiting at
 * most {@code ledger.invariants.request-wait} (202 when it takes longer, or when another evaluation is running: none is
 * started then).
 */
@RestController
@RequestMapping("/api/v1/invariants")
public class InvariantController {

    /**
     * One rule: its stable name and what it requires; its status ({@code holds}, {@code fails}, {@code not_evaluable}, or
     * {@code not_evaluated} before its first evaluation); the numbers it compared; identifiers of what does not meet it;
     * why it cannot be evaluated now; a note that qualifies a result; since when it checks strictly; and when it was
     * evaluated and on whose request.
     */
    public record RuleResponse(
            @Schema(
                    description = "The rule's stable name. One of `entries-balance`, `balances-match-lines`, "
                            + "`held-matches-holds`, `available-not-negative`, `one-event-per-fact`, "
                            + "`projection-matches-ledger`, `operations-have-entries`, "
                            + "`reconciliation-explained` and `seal-chain-verifies`.")
            String invariant,

            @Schema(description = "What the rule requires, in one sentence.")
            String requirement,

            @Schema(
                    description = "The rule's last result. `holds`: the data meets the rule; "
                            + "`not_evaluable`: it could not be evaluated, and `reason` says why; `fails`: "
                            + "the data does not meet it; `not_evaluated`: it was never evaluated for the "
                            + "organization.",
                    allowableValues = {"holds", "not_evaluable", "fails", "not_evaluated"})
            String status,

            @Schema(
                    description = "The numbers the rule compared, by name, in the order of their names; "
                            + "empty before its first evaluation. A rule that several modules check prefixes "
                            + "each name with the module's name and a dot.")
            Map<String, Long> figures,

            @Schema(
                    description = "Identifiers of what does not meet the rule, such as entries or accounts, "
                            + "at most 10 unless configured otherwise; empty unless the rule fails.")
            List<String> examples,

            @Schema(
                    description = "Why the rule could not be evaluated, as a code, or several joined by "
                            + "commas; null unless `status` is `not_evaluable`. `part_missing`: the check of "
                            + "one of its parts was not present where it was evaluated; `check_error`: a "
                            + "check ended in an error; `projection_rebuilding`: the movements projection is "
                            + "being rebuilt; `projection_behind`: lines are still on their way to the "
                            + "projection; `lag_not_measured`: the lag of the projection's consumer has no "
                            + "fresh measurement.",
                    allowableValues = {
                        "part_missing",
                        "check_error",
                        "projection_rebuilding",
                        "projection_behind",
                        "lag_not_measured"
                    })
            String reason,

            @Schema(
                    description = "A code that qualifies the result, or null. `not_enrolled`: the "
                            + "organization is not enrolled in the reconciliation, and the rule holds with "
                            + "nothing to check; `no_file_yet`: no settlement file of the organization has "
                            + "been reconciled yet.",
                    allowableValues = {"not_enrolled", "no_file_yet"})
            String note,

            @Schema(
                    description = "Since when every fact must have its event: an older fact may have lost "
                            + "it to the purge of published events, and is checked only for duplicated "
                            + "events. Set only for `one-event-per-fact` once evaluated; null otherwise.")
            Instant checkedSince,

            @Schema(description = "When the rule was last evaluated; null before its first evaluation.")
            Instant evaluatedAt,

            @Schema(
                    description = "What asked for the rule's last evaluation; null before its first. `job`: "
                            + "the background job; `request`: a request to this API; `command`: an "
                            + "operator's command.",
                    allowableValues = {"job", "request", "command"})
            String trigger) {}

    /** A period during which a rule failed: from when, the numbers of its first and last failing evaluation, until when. */
    public record FailureResponse(
            @Schema(description = "The failure's identifier.")
            UUID id,

            @Schema(
                    description = "The rule that failed, by its stable name. One of `entries-balance`, "
                            + "`balances-match-lines`, `held-matches-holds`, `available-not-negative`, "
                            + "`one-event-per-fact`, `projection-matches-ledger`, `operations-have-entries`, "
                            + "`reconciliation-explained` and `seal-chain-verifies`.")
            String invariant,

            @Schema(description = "When the evaluation that first found the rule failing finished.")
            Instant failingSince,

            @Schema(description = "When the latest evaluation that found it failing finished.")
            Instant lastSeenAt,

            @Schema(
                    description = "When the first evaluation that found the rule holding again finished; "
                            + "null while it still fails. A result of `not_evaluable` leaves the failure "
                            + "open.")
            Instant recoveredAt,

            @Schema(
                    description =
                            "The figures of the first failing evaluation, by name, in the order of " + "their names.")
            Map<String, Long> firstFigures,

            @Schema(
                    description =
                            "The figures of the latest failing evaluation, by name, in the order of " + "their names.")
            Map<String, Long> lastFigures,

            @Schema(
                    description = "Identifiers of what did not meet the rule at the latest failing "
                            + "evaluation, at most 10 unless configured otherwise.")
            List<String> examples,

            @Schema(description = "How many evaluations found the rule failing in this period, from 1.")
            int evaluations) {

        static FailureResponse of(InvariantFailure failure) {
            return new FailureResponse(
                    failure.id(),
                    failure.invariant().code(),
                    failure.failingSince(),
                    failure.lastSeenAt(),
                    failure.recoveredAt(),
                    failure.firstFigures(),
                    failure.lastFigures(),
                    failure.examples(),
                    failure.evaluations());
        }
    }

    /** The last evaluation that finished, and the one running now, if any. */
    public record EvaluationResponse(
            @Schema(description = "When the organization's last finished evaluation started; null before the first.")
            Instant startedAt,

            @Schema(description = "When that evaluation finished; null before the first.")
            Instant finishedAt,

            @Schema(
                    description = "What asked for that evaluation; null before the first. `job`: the "
                            + "background job; `request`: a request to this API; `command`: an operator's "
                            + "command.",
                    allowableValues = {"job", "request", "command"})
            String trigger,

            @Schema(description = "When the evaluation running now started; null when none runs.")
            Instant runningSince,

            @Schema(
                    description = "What asked for the evaluation running now; null when none runs. `job`, "
                            + "`request` or `command`, as in `trigger`.")
            String runningTrigger) {}

    public record InvariantsResponse(
            @Schema(description = "The organization's identifier.")
            UUID organizationId,

            @Schema(description = "The organization's last finished evaluation, and the one running now.")
            EvaluationResponse evaluation,

            @Schema(description = "Every rule with its last result, in the order the `invariant` values are listed.")
            List<RuleResponse> rules,

            @Schema(description = "How many rules failed at their last evaluation.")
            long failing,

            @Schema(description = "How many rules could not be evaluated at their last evaluation.")
            long notEvaluable,

            @Schema(
                    description = "The periods during which a rule failed, open and recovered, the most "
                            + "recently opened first; at most 50.")
            List<FailureResponse> failures) {}

    private static final int FAILURES = 50;

    private final InvariantEvaluator evaluator;
    private final InvariantStore store;
    private final InvariantSettings settings;

    public InvariantController(InvariantEvaluator evaluator, InvariantStore store, InvariantSettings settings) {
        this.evaluator = evaluator;
        this.store = store;
        this.settings = settings;
    }

    @Operation(
            summary = "Reads the organization's invariants and their failures",
            description = "Reads each rule's last result in the organization, its last finished evaluation and any "
                    + "evaluation running now, and the latest 50 periods during which a rule failed. The rules "
                    + "detect an inconsistency in the organization's own data; they neither prevent nor repair it. "
                    + "A rule never evaluated for the organization shows `not_evaluated`.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.INVARIANTS_VIEW)
    public InvariantsResponse read(ActiveOrganization active) {
        active.require(Permission.INVARIANTS_VIEW);
        return response(active.organizationId(), null);
    }

    /**
     * Evaluates the organization's invariants now: 200 with the results; 202 with the results kept so far when the
     * evaluation goes on past the wait, or when another one is running (it says since when).
     */
    @Operation(
            summary = "Evaluates the organization's invariants now",
            description = "Evaluates every rule in the organization now, and waits for the results at most 10 "
                    + "seconds unless configured otherwise. Answers 200 with the new results. Answers 202 when the "
                    + "evaluation goes on past the wait: it keeps its results when it ends, and the answer holds "
                    + "the ones kept before. Answers 202 also when another evaluation of the organization runs: "
                    + "none is started, and `evaluation.runningSince` says since when that one runs.")
    @ApiProblems({})
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "202", description = "Accepted", useReturnTypeSchema = true)
    @PostMapping("/evaluations")
    @RequiresPermission(Permission.INVARIANTS_EVALUATE)
    public ResponseEntity<InvariantsResponse> evaluate(ActiveOrganization active) {
        active.require(Permission.INVARIANTS_EVALUATE);
        Attempt attempt = evaluator.evaluateWithin(
                active.organizationId(), InvariantEvaluator.Trigger.REQUEST, settings.requestWait());
        return switch (attempt) {
            case Done done -> ResponseEntity.ok(response(active.organizationId(), null));
            case Busy busy ->
                ResponseEntity.status(HttpStatus.ACCEPTED)
                        .body(response(
                                active.organizationId(),
                                new InvariantStore.Running(busy.runningSince(), busy.trigger())));
            case StillRunning running ->
                ResponseEntity.status(HttpStatus.ACCEPTED)
                        .body(response(
                                active.organizationId(), new InvariantStore.Running(running.startedAt(), "request")));
        };
    }

    private InvariantsResponse response(UUID organizationId, InvariantStore.Running running) {
        InvariantStore.LastEvaluation last = store.last(organizationId);
        InvariantStore.Running now = running != null ? running : last.running();
        List<InvariantResult> results = store.results(organizationId);
        List<RuleResponse> rules = new ArrayList<>();
        long failing = 0;
        long notEvaluable = 0;
        for (Invariant invariant : Invariant.values()) {
            InvariantResult result = results.stream()
                    .filter(candidate -> candidate.invariant() == invariant)
                    .findFirst()
                    .orElse(null);
            if (result == null) {
                rules.add(new RuleResponse(
                        invariant.code(),
                        invariant.requirement(),
                        "not_evaluated",
                        Map.of(),
                        List.of(),
                        null,
                        null,
                        null,
                        null,
                        null));
                continue;
            }
            failing += result.status() == InvariantStatus.FAILS ? 1 : 0;
            notEvaluable += result.status() == InvariantStatus.NOT_EVALUABLE ? 1 : 0;
            rules.add(new RuleResponse(
                    invariant.code(),
                    invariant.requirement(),
                    result.status().code(),
                    result.figures(),
                    result.examples(),
                    result.reason(),
                    result.note(),
                    result.checkedSince(),
                    result.evaluatedAt(),
                    result.trigger()));
        }
        return new InvariantsResponse(
                organizationId,
                new EvaluationResponse(
                        last.startedAt(),
                        last.finishedAt(),
                        last.trigger(),
                        now == null ? null : now.since(),
                        now == null ? null : now.trigger()),
                rules,
                failing,
                notEvaluable,
                store.failures(organizationId, FAILURES).stream()
                        .map(FailureResponse::of)
                        .toList());
    }
}
