package com.iamcesarcuellar.ledger.payouts.bank.simulator;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Where the simulated bank is and how the ledger talks to it ({@code ledger.payouts.bank}). Its messages are signed
 * with the participant's own key of the simulated rail, kept sealed in {@code payments.rail_keys} (ADR 42, 174).
 *
 * @param url the bank's base address, as the ledger's services reach it: the simulator's
 * @param connectTimeout how long to wait for a connection to the bank
 * @param readTimeout how long to wait for the bank's answer before taking it as no answer
 * @param directoryTtl how long the bank's directory of destination banks is kept before it is asked for again
 */
@ConfigurationProperties("ledger.payouts.bank")
public record BankProperties(String url, Duration connectTimeout, Duration readTimeout, Duration directoryTtl) {

    public BankProperties {
        url = url == null ? "http://localhost:8702" : url;
        connectTimeout = connectTimeout == null ? Duration.ofSeconds(2) : connectTimeout;
        readTimeout = readTimeout == null ? Duration.ofSeconds(15) : readTimeout;
        directoryTtl = directoryTtl == null ? Duration.ofMinutes(10) : directoryTtl;
    }
}
