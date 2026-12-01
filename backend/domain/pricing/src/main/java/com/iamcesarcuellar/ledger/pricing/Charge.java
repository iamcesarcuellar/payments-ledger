package com.iamcesarcuellar.ledger.pricing;

import java.util.UUID;

/**
 * One charge of a payment, as it was written when the payment was credited. {@code base} is the payment's amount (a
 * fee, a withholding) or the fee charged (its VAT); {@code calculatedAmount} is what the rate gave and {@code amount}
 * what was charged, less when the charges did not fit in the payment (ADR 51). {@code versionId} names the version of
 * the price it came from; a withholding also names its rule, its tax and the rule's name as it was applied. The fee
 * carries its fixed part and its bounds. {@code amount} may be zero: the payment's entry then has no line for it.
 */
public record Charge(
        int number,
        ChargeConcept concept,
        WithholdingTax tax,
        String name,
        long base,
        int rate,
        Long fixedAmount,
        Long minimumAmount,
        Long maximumAmount,
        long calculatedAmount,
        long amount,
        UUID versionId,
        UUID ruleId) {}
