package com.iamcesarcuellar.ledger.tests.properties;

import com.iamcesarcuellar.ledger.testing.Property;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.SplittableRandom;

/** Values for the messages' round trips: identifiers, names with what XML must escape, instants, malformed bytes. */
final class MessageText {

    private static final String ID_CHARACTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final List<String> NAME_PARTS = List.of(
            "Camila",
            "Muñoz",
            "Ñandú",
            "O'Neill",
            "Café & Pan",
            "<Tienda>",
            "\"Comillas\"",
            "Peña Ü",
            "Ölçer",
            "Medellín",
            "Bogotá D.C.",
            "a > b",
            "50 % off",
            "日本",
            "🙂");

    private MessageText() {}

    /** An identifier of the rail: letters and digits, up to 35, as ISO 20022's Max35Text takes them. */
    static String id(SplittableRandom random) {
        StringBuilder id = new StringBuilder();
        for (int length = 1 + random.nextInt(35); length > 0; length--) {
            id.append(ID_CHARACTERS.charAt(random.nextInt(ID_CHARACTERS.length())));
        }
        return id.toString();
    }

    static String digits(SplittableRandom random, int length) {
        StringBuilder digits = new StringBuilder();
        for (int index = 0; index < length; index++) {
            digits.append(random.nextInt(10));
        }
        return digits.toString();
    }

    /** A name with spaces, accents and characters XML must escape, trimmed. */
    static String name(SplittableRandom random) {
        StringBuilder name = new StringBuilder();
        for (int parts = 1 + random.nextInt(3); parts > 0; parts--) {
            name.append(name.isEmpty() ? "" : " ").append(Property.pick(random, NAME_PARTS));
        }
        return name.toString();
    }

    /** An instant to the millisecond, as every message writes it. */
    static Instant instant(SplittableRandom random) {
        return Instant.ofEpochMilli(1_600_000_000_000L + random.nextLong(400_000_000_000L));
    }

    /** Bytes that are not the message: cut short, changed, of another namespace, with a document type, or garbage. */
    static byte[] malformed(SplittableRandom random, byte[] valid) {
        String text = new String(valid, StandardCharsets.UTF_8);
        return switch (random.nextInt(7)) {
            case 0 -> java.util.Arrays.copyOf(valid, random.nextInt(Math.max(1, valid.length)));
            case 1 -> {
                byte[] changed = valid.clone();
                for (int flips = 1 + random.nextInt(8); flips > 0; flips--) {
                    changed[random.nextInt(changed.length)] = (byte) random.nextInt(256);
                }
                yield changed;
            }
            case 2 ->
                text.replace("urn:iso:std:iso:20022:tech:xsd:", "urn:example:other:")
                        .getBytes(StandardCharsets.UTF_8);
            case 3 ->
                ("<?xml version=\"1.0\"?><!DOCTYPE d [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
                                + text.substring(text.indexOf("<Document")))
                        .replace("</Document>", "&x;</Document>")
                        .getBytes(StandardCharsets.UTF_8);
            case 4 -> new byte[0];
            case 5 -> {
                byte[] garbage = new byte[1 + random.nextInt(400)];
                random.nextBytes(garbage);
                yield garbage;
            }
            default -> "{\"not\":\"xml\"}".getBytes(StandardCharsets.UTF_8);
        };
    }
}
