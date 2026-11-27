package com.iamcesarcuellar.ledger.reconciliation;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * The five types of difference, a classification of this product (ADR 93). The amount of each difference is what the
 * file says minus what the ledger says of one element, as an effect on the organization's position at the rail.
 */
public enum DifferenceType {
    /** A line of the file that no line of the ledger answers. */
    MISSING_IN_LEDGER,
    /** A line of the ledger recorded before the file's cut that no file carries and nothing else explains. */
    MISSING_IN_RAIL,
    /** The same reference on both sides, in the same direction, with another amount. */
    AMOUNT_MISMATCH,
    /** A line of a file whose reference and direction an earlier line of a file already carries. */
    DUPLICATE,
    /**
     * What was missing arrived after its adjustment was approved (in a later file, recorded by the ledger after the
     * cut, or the reversal of the line): its entry undoes that adjustment.
     */
    LATE;

    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<DifferenceType> parse(String code) {
        return Arrays.stream(values()).filter(type -> type.code().equals(code)).findFirst();
    }
}
