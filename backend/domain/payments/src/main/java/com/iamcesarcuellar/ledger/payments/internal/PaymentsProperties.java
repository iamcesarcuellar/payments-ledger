package com.iamcesarcuellar.ledger.payments.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How the ledger handles incoming payments ({@code ledger.payments}).
 *
 * @param maxAmount the largest incoming payment, in minor units of COP: COP 12,110,000 (1,000 UVB of 2026)
 * @param confirmationWait how long an accepted payment waits for the rail's confirmation before the worker asks
 * @param returnWait how long a pending return waits for the rail's answer before the worker asks
 * @param returnHold how long the hold of a return lasts: longer than any return takes to be resolved
 * @param keyWait how long a key registration or cancellation may stay half-done before the worker settles it
 * @param qrCity the merchant city written in QR codes
 */
@ConfigurationProperties("ledger.payments")
public record PaymentsProperties(
        Long maxAmount,
        Duration confirmationWait,
        Duration returnWait,
        Duration returnHold,
        Duration keyWait,
        String qrCity) {

    public PaymentsProperties {
        maxAmount = maxAmount == null ? 1_211_000_000L : maxAmount;
        confirmationWait = confirmationWait == null ? Duration.ofSeconds(30) : confirmationWait;
        returnWait = returnWait == null ? Duration.ofSeconds(30) : returnWait;
        returnHold = returnHold == null ? Duration.ofDays(30) : returnHold;
        keyWait = keyWait == null ? Duration.ofMinutes(2) : keyWait;
        qrCity = qrCity == null ? "Medellin" : qrCity;
    }
}
