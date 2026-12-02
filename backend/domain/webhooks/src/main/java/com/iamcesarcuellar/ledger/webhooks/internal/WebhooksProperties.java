package com.iamcesarcuellar.ledger.webhooks.internal;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How webhooks are delivered ({@code ledger.webhooks}).
 *
 * @param maxAttempts       attempts of a delivery before it ends failed, the first one included
 * @param firstRetry        the wait after the first failed attempt; each later wait is {@code backoffMultiplier} times
 *                          the one before, up to {@code maxRetryWait}
 * @param backoffMultiplier how much each wait grows
 * @param maxRetryWait      the longest wait between two attempts
 * @param timeout           how long an attempt may take, connection included: past it, the attempt failed
 * @param disableAfter      failed deliveries in a row after which the system disables a destination
 * @param batchSize         deliveries the sender takes at a time
 * @param internalReceivers hosts inside the network that destinations may name: only a local stack or the tests name
 *                          any (its test receivers, ADR 170); empty everywhere else
 * @param maxResponseBytes  the most of a destination's answer that is read: past it, the connection is closed
 */
@ConfigurationProperties("ledger.webhooks")
public record WebhooksProperties(
        Integer maxAttempts,
        Duration firstRetry,
        Integer backoffMultiplier,
        Duration maxRetryWait,
        Duration timeout,
        Integer disableAfter,
        Integer batchSize,
        List<String> internalReceivers,
        Integer maxResponseBytes) {

    public WebhooksProperties {
        maxAttempts = maxAttempts == null ? 5 : maxAttempts;
        firstRetry = firstRetry == null ? Duration.ofSeconds(5) : firstRetry;
        backoffMultiplier = backoffMultiplier == null ? 2 : backoffMultiplier;
        maxRetryWait = maxRetryWait == null ? Duration.ofHours(1) : maxRetryWait;
        timeout = timeout == null ? Duration.ofSeconds(5) : timeout;
        disableAfter = disableAfter == null ? 3 : disableAfter;
        batchSize = batchSize == null ? 20 : batchSize;
        internalReceivers = internalReceivers == null
                ? List.of()
                : internalReceivers.stream().filter(host -> !host.isBlank()).toList();
        maxResponseBytes = maxResponseBytes == null ? 64 * 1024 : maxResponseBytes;
        if (maxAttempts < 1 || backoffMultiplier < 1 || disableAfter < 1 || batchSize < 1 || maxResponseBytes < 0) {
            throw new IllegalStateException(
                    "ledger.webhooks: attempts, multiplier, disable-after and batch size are positive");
        }
    }

    /** The wait after the attempt numbered {@code attempt} failed: the first retry, multiplied for each later one. */
    public Duration retryWait(int attempt) {
        Duration wait = firstRetry;
        for (int step = 1; step < attempt && wait.compareTo(maxRetryWait) < 0; step++) {
            wait = wait.multipliedBy(backoffMultiplier);
        }
        return wait.compareTo(maxRetryWait) > 0 ? maxRetryWait : wait;
    }

    /** How long a delivery taken by the sender stays out of other senders' reach: its attempt and some margin. */
    public Duration lease() {
        return timeout.plusSeconds(30);
    }
}
