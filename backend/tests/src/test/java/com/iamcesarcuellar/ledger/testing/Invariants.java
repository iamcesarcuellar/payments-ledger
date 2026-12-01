package com.iamcesarcuellar.ledger.testing;

import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator;
import com.iamcesarcuellar.ledger.common.invariants.InvariantResult;
import com.iamcesarcuellar.ledger.common.invariants.InvariantStatus;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The product's invariants, evaluated in a test with the same list and the same evaluator that {@code make invariants}
 * runs (ADR 115, 126): first every pending event is published, so that the projection and the ledger's copy of
 * reconciliation have caught up; then every rule must hold. A rule that fails, or that cannot be evaluated, fails the test
 * with what the rule said.
 */
public final class Invariants {

    private Invariants() {}

    public static void hold(UUID... organizations) {
        TestEvents.publish();
        InvariantEvaluator evaluator = TestApplication.bean(InvariantEvaluator.class);
        for (UUID organizationId : organizations) {
            InvariantEvaluator.Attempt attempt = Await.value(
                    "an evaluation of " + organizationId + " that is not busy",
                    java.time.Duration.ofSeconds(60),
                    () -> {
                        InvariantEvaluator.Attempt tried =
                                evaluator.evaluate(organizationId, InvariantEvaluator.Trigger.COMMAND);
                        return tried instanceof InvariantEvaluator.Busy ? null : tried;
                    });
            if (!(attempt instanceof InvariantEvaluator.Done done)) {
                throw new AssertionError("The invariants of " + organizationId + " could not be evaluated: " + attempt);
            }
            List<InvariantResult> broken = done.results().stream()
                    .filter(result -> result.status() != InvariantStatus.HOLDS)
                    .toList();
            if (!broken.isEmpty()) {
                throw new AssertionError("Invariants of organization " + organizationId + " do not hold: "
                        + broken.stream()
                                .map(result -> result.invariant().code() + " "
                                        + result.status().code() + " " + result.figures()
                                        + (result.reason() == null ? "" : " (" + result.reason() + ")")
                                        + (result.examples().isEmpty() ? "" : " examples " + result.examples()))
                                .collect(Collectors.joining("; "))
                        + "; " + TestRun.repeat());
            }
        }
    }
}
