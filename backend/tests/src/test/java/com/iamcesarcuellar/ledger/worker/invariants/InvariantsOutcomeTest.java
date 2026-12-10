package com.iamcesarcuellar.ledger.worker.invariants;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * What {@code make invariants} says at the end comes from the worker's answer: an organization that was still being
 * evaluated elsewhere after the wait is not a rule that fails. Before, both ended in the same "An invariant fails".
 */
@Tag("unit")
class InvariantsOutcomeTest {

    @Test
    void anOrganizationOnlyBusyIsToldApartFromARuleThatFails() {
        assertThat(InvariantsEndpoint.outcome(0, 0)).as("every rule holds").isEqualTo("holds");
        assertThat(InvariantsEndpoint.outcome(0, 1))
                .as("one organization still claimed elsewhere")
                .isEqualTo("busy");
        assertThat(InvariantsEndpoint.outcome(1, 0)).as("a rule fails").isEqualTo("fails");
        assertThat(InvariantsEndpoint.outcome(2, 3))
                .as("a rule fails, whatever else")
                .isEqualTo("fails");
    }
}
