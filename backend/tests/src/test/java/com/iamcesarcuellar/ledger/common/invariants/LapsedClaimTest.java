package com.iamcesarcuellar.ledger.common.invariants;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * An evaluation of the invariants whose claim lapsed (a process that stopped answering for longer than the lease), and
 * was taken by a second evaluation, ends after all: it leaves the second one's claim alone, so that a third evaluation is
 * told the organization is busy instead of starting beside the second. Before, ending cleared the claim by the
 * organization alone, whoever held it.
 */
@Tag("edge-cases")
class LapsedClaimTest {

    @Test
    void anEvaluationWhoseClaimLapsedLeavesTheNewerClaimWhenItEnds() {
        TestOrg organization = TestOrg.create();
        InvariantStore store = TestApplication.bean(InvariantStore.class);
        Duration lease = TestApplication.bean(InvariantSettings.class).lease();
        Instant first = TestApplication.CLOCK.instant().truncatedTo(ChronoUnit.MILLIS);
        assertThat(store.claim(organization.id, "command", first, first.minus(lease)))
                .as("the first evaluation's claim")
                .isEmpty();
        Instant second = first.plus(lease).plusSeconds(1);
        assertThat(store.claim(organization.id, "job", second, second.minus(lease)))
                .as("the lapsed claim, taken by a second evaluation")
                .isEmpty();
        store.release(organization.id, first, null, "command", null);
        Instant third = second.plusSeconds(1);
        Optional<InvariantStore.Running> busy = store.claim(organization.id, "command", third, third.minus(lease));
        assertThat(busy)
                .as("a third evaluation, once the first ended and while the second runs")
                .isPresent();
        assertThat(busy.get().since()).as("the claim it is told of").isEqualTo(second);
        assertThat(busy.get().trigger()).isEqualTo("job");
        store.release(organization.id, second, null, "job", null);
        Instant fourth = third.plusSeconds(1);
        assertThat(store.claim(organization.id, "command", fourth, fourth.minus(lease)))
                .as("an evaluation once the second ended")
                .isEmpty();
        store.release(organization.id, fourth, null, "command", null);
        assertThat(store.last(organization.id).running())
                .as("the organization, unclaimed at the end")
                .isNull();
    }
}
