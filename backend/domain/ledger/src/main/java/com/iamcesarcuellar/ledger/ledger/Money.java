package com.iamcesarcuellar.ledger.ledger;

/**
 * Limits of amounts, all integers of a currency's minor unit (ADR 25). Each one is also a constraint of
 * the database, and every value the API returns stays within what a JSON number carries exactly.
 */
public final class Money {

    /** The largest amount of a line, and the largest total of an entry in one currency (10^15 - 1). */
    public static final long MAX_AMOUNT = 999_999_999_999_999L;
    /** The largest running total of debits or of credits of one account: 2^53 - 1. */
    public static final long MAX_TURNOVER = 9_007_199_254_740_991L;
    public static final int MIN_LINES = 2;
    public static final int MAX_LINES = 100;
    public static final int MAX_DESCRIPTION_LENGTH = 200;

    private Money() {
    }
}
