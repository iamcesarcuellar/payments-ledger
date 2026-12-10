package com.iamcesarcuellar.ledger.worker.invariants;

import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator;
import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator.Attempt;
import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator.Busy;
import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator.Done;
import com.iamcesarcuellar.ledger.common.invariants.InvariantOrganizations;
import com.iamcesarcuellar.ledger.common.invariants.InvariantResult;
import com.iamcesarcuellar.ledger.common.invariants.InvariantSettings;
import com.iamcesarcuellar.ledger.common.invariants.InvariantStatus;
import com.iamcesarcuellar.ledger.common.invariants.InvariantStore;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.actuate.endpoint.annotation.Selector;
import org.springframework.boot.actuate.endpoint.annotation.WriteOperation;
import org.springframework.stereotype.Component;

/**
 * The invariants on the worker's management endpoint {@code /actuator/invariants} (ADR 83, 115), reached only from inside
 * the stack and with the worker's operations token (ADR 178; {@code make invariants} runs it in the worker's container):
 *
 * <ul>
 *   <li>{@code GET /actuator/invariants}: in how many organizations each rule fails now, by its last result;</li>
 *   <li>{@code POST /actuator/invariants/all} or {@code /<organization>}: evaluate every organization of the database, or
 *       one, now. {@code ok} is false when a rule fails anywhere, or when an organization whose evaluation runs elsewhere
 *       was still claimed after the wait; {@code outcome} says which ({@code fails}, {@code busy} or {@code holds}), and
 *       the make target ends with an error for either, saying which. A rule that cannot be evaluated now is not a
 *       failure.</li>
 * </ul>
 */
@Component
@Endpoint(id = "invariants")
class InvariantsEndpoint {

    /** How long between two tries of an organization whose evaluation is running elsewhere. */
    private static final long BUSY_PAUSE_MILLIS = 500;

    private final InvariantEvaluator evaluator;
    private final InvariantStore store;
    private final InvariantOrganizations organizations;
    private final InvariantSettings settings;

    InvariantsEndpoint(
            InvariantEvaluator evaluator,
            InvariantStore store,
            InvariantOrganizations organizations,
            InvariantSettings settings) {
        this.evaluator = evaluator;
        this.store = store;
        this.organizations = organizations;
        this.settings = settings;
    }

    @ReadOperation
    public Map<String, Object> status() {
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("failingOrganizationsByRule", store.failingByInvariant());
        return answer;
    }

    @WriteOperation
    public Map<String, Object> evaluate(@Selector String target) throws InterruptedException {
        List<UUID> targets = "all".equals(target) ? organizations.all() : List.of(UUID.fromString(target));
        long failing = 0;
        long notEvaluable = 0;
        long busy = 0;
        List<Map<String, Object>> results = new ArrayList<>();
        for (UUID organizationId : targets) {
            Attempt attempt = evaluator.evaluate(organizationId, InvariantEvaluator.Trigger.COMMAND);
            // An evaluation running elsewhere is waited for until it ends, or until its claim lapses (the lease) and
            // this one takes the organization over: one over a large history takes minutes.
            long deadline = System.nanoTime() + settings.lease().plusSeconds(30).toNanos();
            while (attempt instanceof Busy && System.nanoTime() < deadline) {
                Thread.sleep(BUSY_PAUSE_MILLIS);
                attempt = evaluator.evaluate(organizationId, InvariantEvaluator.Trigger.COMMAND);
            }
            if (!(attempt instanceof Done done)) {
                busy++;
                Map<String, Object> busyOne = new java.util.LinkedHashMap<>();
                busyOne.put("organizationId", organizationId);
                busyOne.put("busy", true);
                results.add(busyOne);
                continue;
            }
            long fails = done.results().stream()
                    .filter(result -> result.status() == InvariantStatus.FAILS)
                    .count();
            long waits = done.results().stream()
                    .filter(result -> result.status() == InvariantStatus.NOT_EVALUABLE)
                    .count();
            failing += fails > 0 ? 1 : 0;
            notEvaluable += waits;
            // Of every organization, only those that need a look; of one organization, every rule.
            if (!"all".equals(target) || fails > 0 || waits > 0) {
                Map<String, Object> organization = new LinkedHashMap<>();
                organization.put("organizationId", organizationId);
                organization.put(
                        "rules",
                        done.results().stream()
                                .filter(result -> !"all".equals(target) || result.status() != InvariantStatus.HOLDS)
                                .map(InvariantsEndpoint::rule)
                                .toList());
                results.add(organization);
            }
        }
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("ok", failing == 0 && busy == 0);
        answer.put("outcome", outcome(failing, busy));
        answer.put("organizations", targets.size());
        answer.put("organizationsFailing", failing);
        answer.put("rulesNotEvaluable", notEvaluable);
        answer.put("organizationsBusy", busy);
        answer.put("results", results);
        return answer;
    }

    /**
     * What the evaluation came to, for the make target to say it: {@code fails} when a rule fails in some organization;
     * {@code busy} when none fails, but an organization was still being evaluated elsewhere after the wait, so it was not
     * evaluated now; {@code holds} otherwise.
     */
    static String outcome(long organizationsFailing, long organizationsBusy) {
        if (organizationsFailing > 0) {
            return "fails";
        }
        return organizationsBusy > 0 ? "busy" : "holds";
    }

    private static Map<String, Object> rule(InvariantResult result) {
        Map<String, Object> rule = new LinkedHashMap<>();
        rule.put("invariant", result.invariant().code());
        rule.put("status", result.status().code());
        rule.put("figures", result.figures());
        if (!result.examples().isEmpty()) {
            rule.put("examples", result.examples());
        }
        if (result.reason() != null) {
            rule.put("reason", result.reason());
        }
        if (result.note() != null) {
            rule.put("note", result.note());
        }
        return rule;
    }
}
