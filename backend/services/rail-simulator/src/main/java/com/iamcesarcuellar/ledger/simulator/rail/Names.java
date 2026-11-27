package com.iamcesarcuellar.ledger.simulator.rail;

/**
 * Holders' names as a payer sees them before confirming: each word keeps its first three characters (the first
 * one when it has three or fewer) and the rest become asterisks, as in "Tie*** La Flo***** S**".
 */
final class Names {

    private Names() {
    }

    static String masked(String name) {
        if (name == null || name.isBlank()) {
            return "";
        }
        StringBuilder masked = new StringBuilder();
        for (String word : name.strip().split("\\s+")) {
            if (masked.length() > 0) {
                masked.append(' ');
            }
            int[] characters = word.codePoints().toArray();
            int shown = characters.length <= 3 ? 1 : 3;
            for (int index = 0; index < characters.length; index++) {
                if (index < shown) {
                    masked.appendCodePoint(characters[index]);
                } else {
                    masked.append('*');
                }
            }
        }
        return masked.toString();
    }
}
