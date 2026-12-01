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
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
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
 * repair it. Every role reads them; owners and admins evaluate now, waiting at most {@code ledger.invariants.request-wait}
 * (202 when it takes longer, or when another evaluation is running: none is started then).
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
            String invariant,
            String requirement,
            String status,
            Map<String, Long> figures,
            List<String> examples,
            String reason,
            String note,
            Instant checkedSince,
            Instant evaluatedAt,
            String trigger) {}

    /** A period during which a rule failed: from when, the numbers of its first and last failing evaluation, until when. */
    public record FailureResponse(
            UUID id,
            String invariant,
            Instant failingSince,
            Instant lastSeenAt,
            Instant recoveredAt,
            Map<String, Long> firstFigures,
            Map<String, Long> lastFigures,
            List<String> examples,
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
            Instant startedAt, Instant finishedAt, String trigger, Instant runningSince, String runningTrigger) {}

    public record InvariantsResponse(
            UUID organizationId,
            EvaluationResponse evaluation,
            List<RuleResponse> rules,
            long failing,
            long notEvaluable,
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
