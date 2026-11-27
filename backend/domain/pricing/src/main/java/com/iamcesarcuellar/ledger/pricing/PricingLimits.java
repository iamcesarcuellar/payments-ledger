package com.iamcesarcuellar.ledger.pricing;

import java.time.Duration;

/** The limits of prices, each one also a constraint of the database (ADR 49, 51, 54). */
public final class PricingLimits {

    /**
     * The most withholding rules that may be on at once. A payment's entry has a line pair per charge (the wallet's
     * debit and the account's credit): with the fee, its VAT and ten withholdings it has 26 lines, well within the
     * ledger's 100 (ADR 51).
     */
    public static final int MAX_ENABLED_WITHHOLDINGS = 10;
    /** The rates of the rules that are on add up to at most 100 %. */
    public static final int MAX_TOTAL_WITHHOLDING_RATE = Rates.SCALE;
    /** The shortest release delay other than zero: the shortest life of a hold. */
    public static final Duration MIN_RELEASE_DELAY = Duration.ofMinutes(1);
    /** The longest release delay: the longest life of a hold, 30 days of 24 hours. */
    public static final Duration MAX_RELEASE_DELAY = Duration.ofDays(30);
    /** The largest fixed part or bound of a fee, as any amount of the ledger. */
    public static final long MAX_AMOUNT = 999_999_999_999_999L;

    private PricingLimits() {
    }
}
