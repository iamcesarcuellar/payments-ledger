package com.iamcesarcuellar.ledger.accounts;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A holder's identity document: its type and its number, written the one way the ledger stores it. Card
 * numbers (CC, CE) are digits; a NIT is its number, a hyphen and its check digit (999000222-3), which must be
 * the one the DIAN's algorithm gives; a passport number is letters and digits in capitals. Dots and spaces a
 * person types are left out. A type and a number belong to one holder of an organization at most.
 */
public record HolderDocument(DocumentType type, String number) {

    private static final Pattern CARD = Pattern.compile("[1-9][0-9]{2,9}");
    private static final Pattern NIT = Pattern.compile("([0-9]{5,15})-?([0-9])");
    private static final Pattern PASSPORT = Pattern.compile("[A-Z0-9]{5,20}");
    /** The DIAN's weights, applied from the rightmost digit of the number leftwards. */
    private static final int[] WEIGHTS = {3, 7, 13, 17, 19, 23, 29, 37, 41, 43, 47, 53, 59, 67, 71};

    /** Why a document was refused: the {@code reason} member of document-invalid. */
    public enum Invalid {
        FORMAT,
        CHECK_DIGIT;

        public String code() {
            return Codes.of(this);
        }
    }

    /** The document as stored, or the document-invalid problem, pointing at {@code #/number}. */
    public static HolderDocument of(DocumentType type, String typed) {
        return of(type, typed, "#/number");
    }

    /** The document as stored, or the document-invalid problem, pointing where the request carried the number. */
    public static HolderDocument of(DocumentType type, String typed, String pointer) {
        String text = typed == null
                ? ""
                : typed.replace(".", "").replace(" ", "").strip().toUpperCase(Locale.ROOT);
        return switch (type) {
            case CC, CE -> {
                if (!CARD.matcher(text).matches()) {
                    throw AccountsProblems.documentInvalid(type, Invalid.FORMAT, pointer);
                }
                yield new HolderDocument(type, text);
            }
            case PP -> {
                if (!PASSPORT.matcher(text).matches()) {
                    throw AccountsProblems.documentInvalid(type, Invalid.FORMAT, pointer);
                }
                yield new HolderDocument(type, text);
            }
            case NIT -> {
                Matcher nit = NIT.matcher(text);
                if (!nit.matches()) {
                    throw AccountsProblems.documentInvalid(type, Invalid.FORMAT, pointer);
                }
                if (checkDigit(nit.group(1)) != nit.group(2).charAt(0) - '0') {
                    throw AccountsProblems.documentInvalid(type, Invalid.CHECK_DIGIT, pointer);
                }
                yield new HolderDocument(type, nit.group(1) + "-" + nit.group(2));
            }
        };
    }

    /**
     * The check digit of a NIT, as the DIAN computes it: from right to left each digit is multiplied by 3, 7,
     * 13, 17, 19, 23, 29, 37, 41, 43, 47, 53, 59, 67 and 71; the remainder of the sum divided by 11 is the
     * digit when it is 0 or 1, and 11 minus the remainder otherwise.
     */
    public static int checkDigit(String number) {
        int sum = 0;
        for (int index = 0; index < number.length(); index++) {
            int digit = number.charAt(number.length() - 1 - index) - '0';
            sum += digit * WEIGHTS[index];
        }
        int remainder = sum % 11;
        return remainder <= 1 ? remainder : 11 - remainder;
    }
}
