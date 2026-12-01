package com.iamcesarcuellar.ledger.ledger.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the sealed ledger, under {@code ledger.seals} (ADR 106, 109): the most entries one seal takes (at most
 * 5000, the database's own limit), and the margin past which an entry sealed after the seal before its own was made is
 * shown as a warning. The worker's job has its own switch and interval ({@code ledger.seals.sealing.*}).
 */
@ConfigurationProperties("ledger.seals")
public record SealSettings(
        @DefaultValue("1000") int maxEntries,
        @DefaultValue("PT1M") Duration lateEntryMargin) {

    public SealSettings {
        if (maxEntries < 1 || maxEntries > 5000) {
            throw new IllegalArgumentException("ledger.seals.max-entries is between 1 and 5000");
        }
    }
}
