package com.iamcesarcuellar.ledger.pricing;

import java.time.Instant;
import java.util.UUID;

/**
 * An incoming payment about to be credited to a wallet: its identifier in the payments module, the wallet, the rail it
 * came through and its amount in minor units of {@code currency}. The charges take the prices in effect at the instant
 * they are read, never before {@code notBefore} (the payment's previous step).
 */
public record PaymentToCharge(
        UUID organizationId,
        UUID paymentId,
        UUID walletId,
        Rail rail,
        long amount,
        String currency,
        Instant notBefore) {}
