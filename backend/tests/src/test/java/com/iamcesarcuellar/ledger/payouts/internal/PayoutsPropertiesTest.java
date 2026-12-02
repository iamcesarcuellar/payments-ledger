package com.iamcesarcuellar.ledger.payouts.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The payouts' settings ({@code ledger.payouts}): what is left unset takes the product's rule, what is set is kept, and
 * a limit or a batch size out of its range stops the application at its start instead of letting a payout through.
 */
@Tag("unit")
class PayoutsPropertiesTest {

    @Test
    void whatIsLeftUnsetTakesTheProductsRules() {
        PayoutsProperties unset = new PayoutsProperties(null, null, null, null, null, null, null);
        assertThat(unset.minAmount()).isEqualTo(100_000L);
        assertThat(unset.maxAmount()).isEqualTo(5_000_000_000L);
        assertThat(unset.batchSize()).isEqualTo(500);
        assertThat(unset.cutoff()).isEqualTo("0 0 15 * * MON-FRI");
        assertThat(unset.cutoffZone()).isEqualTo("America/Bogota");
        assertThat(unset.statusWait()).isEqualTo(Duration.ofMinutes(1));
        assertThat(unset.statusInterval()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void whatIsSetIsKeptUpToTheEdgesOfItsRange() {
        PayoutsProperties set = new PayoutsProperties(
                1L, 999_999_999_999_999L, 10_000, "0 30 9 * * *", "UTC", Duration.ofSeconds(5), Duration.ofSeconds(2));
        assertThat(set.minAmount()).isEqualTo(1L);
        assertThat(set.maxAmount()).isEqualTo(999_999_999_999_999L);
        assertThat(set.batchSize()).isEqualTo(10_000);
        assertThat(set.cutoff()).isEqualTo("0 30 9 * * *");
        assertThat(set.cutoffZone()).isEqualTo("UTC");
        assertThat(set.statusWait()).isEqualTo(Duration.ofSeconds(5));
        assertThat(set.statusInterval()).isEqualTo(Duration.ofSeconds(2));
        assertThat(new PayoutsProperties(7L, 7L, 1, null, null, null, null).batchSize())
                .as("a single payout per batch, and one amount only")
                .isEqualTo(1);
    }

    @Test
    void aSmallestPayoutBelowOneIsRefused() {
        assertThatThrownBy(() -> new PayoutsProperties(0L, null, null, null, null, null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("min-amount and max-amount");
    }

    @Test
    void aLargestPayoutBelowTheSmallestIsRefused() {
        assertThatThrownBy(() -> new PayoutsProperties(200_000L, 100_000L, null, null, null, null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("min-amount and max-amount");
    }

    @Test
    void aLargestPayoutPastWhatAnAmountHoldsIsRefused() {
        assertThatThrownBy(() -> new PayoutsProperties(null, 1_000_000_000_000_000L, null, null, null, null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("min-amount and max-amount");
    }

    @Test
    void aBatchOfNoPayoutIsRefused() {
        assertThatThrownBy(() -> new PayoutsProperties(null, null, 0, null, null, null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("batch-size");
    }

    @Test
    void aBatchLargerThanItsLimitIsRefused() {
        assertThatThrownBy(() -> new PayoutsProperties(null, null, 10_001, null, null, null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("batch-size");
    }
}
