package com.iamcesarcuellar.ledger.common.privacy;

/**
 * How the API and the panel show a person's identity document or a bank account number (ADR 180): four asterisks for
 * whatever is hidden, then the last characters, at most four and never more than half of the value, so neither the
 * hidden part nor the length is told. The few answers that must carry the value whole say so, with their permission.
 */
public final class Masks {

    /** What stands for the hidden characters, however many they are. */
    public static final String HIDDEN = "****";

    private static final int SHOWN = 4;

    private Masks() {}

    /** The value masked; nothing for nothing. */
    public static String masked(String value) {
        if (value == null) {
            return null;
        }
        String text = value.strip();
        int shown = Math.min(SHOWN, text.length() / 2);
        return HIDDEN + text.substring(text.length() - shown);
    }
}
