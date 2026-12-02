package com.iamcesarcuellar.ledger.common.reports;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * Writes the rows of a report as CSV (RFC 4180): UTF-8 without a byte order mark, comma separated, CRLF after every row,
 * a field quoted only when it holds a comma, a quote or a line break. Amounts are integers of the currency's minor unit;
 * instants are UTC with milliseconds; a text that starts as a formula starts with an apostrophe. The same rows give the
 * same bytes, every time.
 */
public final class Csv {

    private static final DateTimeFormatter INSTANT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

    private final OutputStream out;
    private final StringBuilder row = new StringBuilder(256);
    private long bytes;
    private long rows;

    public Csv(OutputStream out) {
        this.out = out;
    }

    /** Writes one row of these values: null is an empty field. */
    public Csv row(Object... values) {
        row.setLength(0);
        for (int index = 0; index < values.length; index++) {
            if (index > 0) {
                row.append(',');
            }
            append(values[index]);
        }
        row.append("\r\n");
        byte[] encoded = row.toString().getBytes(StandardCharsets.UTF_8);
        try {
            out.write(encoded);
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
        bytes += encoded.length;
        rows++;
        return this;
    }

    public long bytes() {
        return bytes;
    }

    public long rows() {
        return rows;
    }

    public void flush() {
        try {
            out.flush();
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    /** An instant as every report writes it. */
    public static String instant(Instant instant) {
        return instant == null ? null : INSTANT.format(instant);
    }

    /**
     * A text a spreadsheet would take for a formula, and run when the file is opened, starts with an apostrophe (ADR
     * 166): the spreadsheet shows the text as it is and keeps the apostrophe out of sight. Numbers, instants and
     * identifiers are written as they are, so an amount below zero stays a number.
     */
    static String neutralized(String text) {
        if (text.isEmpty()) {
            return text;
        }
        return switch (text.charAt(0)) {
            case '=', '+', '-', '@', '\t', '\r' -> "'" + text;
            default -> text;
        };
    }

    private void append(Object value) {
        if (value == null) {
            return;
        }
        String text = switch (value) {
            case Instant instant -> instant(instant);
            case UUID id -> id.toString();
            case Number number -> number.toString();
            case Boolean bool -> bool.toString();
            case CharSequence chars -> neutralized(chars.toString());
            default -> neutralized(value.toString());
        };
        if (text.indexOf(',') < 0 && text.indexOf('"') < 0 && text.indexOf('\n') < 0 && text.indexOf('\r') < 0) {
            row.append(text);
            return;
        }
        row.append('"').append(text.replace("\"", "\"\"")).append('"');
    }
}
