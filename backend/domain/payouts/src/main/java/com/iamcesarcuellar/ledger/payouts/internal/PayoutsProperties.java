package com.iamcesarcuellar.ledger.payouts.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How the ledger handles payouts ({@code ledger.payouts}). The limits, the size of a batch and the cutoff are rules of
 * this product, not norms of any bank.
 *
 * @param minAmount the smallest payout, in minor units of COP: COP 1,000
 * @param maxAmount the largest payout, in minor units of COP: COP 50,000,000
 * @param batchSize the most payouts one batch takes; the rest go into further batches of the same cut
 * @param cutoff when the worker cuts the batches: a cron expression (seconds first) in {@code cutoffZone}
 * @param cutoffZone the time zone of the cutoff: Colombia's
 * @param statusWait how long after a batch was sent the worker starts asking the bank how it stands
 * @param statusInterval how long the worker waits before asking about the same batch again
 */
@ConfigurationProperties("ledger.payouts")
public record PayoutsProperties(
        Long minAmount,
        Long maxAmount,
        Integer batchSize,
        String cutoff,
        String cutoffZone,
        Duration statusWait,
        Duration statusInterval) {

    public PayoutsProperties {
        minAmount = minAmount == null ? 100_000L : minAmount;
        maxAmount = maxAmount == null ? 5_000_000_000L : maxAmount;
        if (minAmount < 1 || maxAmount < minAmount || maxAmount > 999_999_999_999_999L) {
            throw new IllegalStateException(
                    "ledger.payouts.min-amount and max-amount go from 1 to 999999999999999, in order");
        }
        batchSize = batchSize == null ? 500 : batchSize;
        if (batchSize < 1 || batchSize > 10_000) {
            throw new IllegalStateException("ledger.payouts.batch-size goes from 1 to 10000");
        }
        cutoff = cutoff == null ? "0 0 15 * * MON-FRI" : cutoff;
        cutoffZone = cutoffZone == null ? "America/Bogota" : cutoffZone;
        statusWait = statusWait == null ? Duration.ofMinutes(1) : statusWait;
        statusInterval = statusInterval == null ? Duration.ofSeconds(30) : statusInterval;
    }
}
