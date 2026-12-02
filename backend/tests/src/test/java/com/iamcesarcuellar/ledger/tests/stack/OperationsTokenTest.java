package com.iamcesarcuellar.ledger.tests.stack;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Stack;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The workers' operations, as the stack's workers serve them (ADR 178): without the operations token, or with another,
 * every operation is answered 401 before it runs; with it, it runs; the health, which Docker asks, asks for nothing.
 */
@Tag("stack")
class OperationsTokenTest {

    private static final List<String> WORKERS =
            List.of("worker", "stack-worker-webhooks", "stack-worker-reconciliation");

    @Test
    void everyWorkerAsksForItsTokenBeforeAnyOperationAndNotForItsHealth() {
        for (String worker : WORKERS) {
            for (String authorization : new String[] {null, "Bearer another-token-of-the-stack-tests"}) {
                for (String[] operation : new String[][] {
                    {"GET", "/events"},
                    {"GET", "/seals"},
                    {"POST", "/invariants/all"},
                    {"POST", "/events/drill/webhooks/off"}
                }) {
                    Api.Reply refused = Stack.workerWith(worker, operation[0], operation[1], authorization);
                    assertThat(refused.status()).as(worker + " " + operation[1]).isEqualTo(401);
                    assertThat(refused.string("/type")).endsWith("#authentication-required");
                    assertThat(refused.headers().firstValue("WWW-Authenticate")).isPresent();
                }
            }
            assertThat(Stack.workerWith(worker, "GET", "/health/readiness", null)
                            .status())
                    .isEqualTo(200);
            assertThat(Stack.worker(worker, "GET", "/events").status())
                    .as(worker)
                    .isEqualTo(200);
        }
    }
}
