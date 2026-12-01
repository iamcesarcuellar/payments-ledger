package com.iamcesarcuellar.ledger.ledger.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * The canonical form of the sealed ledger, version {@value #VERSION} (ADR 107): fixed text, UTF-8, one field per line in
 * a fixed order, each line ended by a line feed. An entry is written with every field it has and every line, by line
 * number; a seal with every field of its header, its totals by currency and the fingerprint of the seal before it. The
 * SHA-256 of an entry's form is its digest; the SHA-256 of a seal's form is its chained fingerprint. Changing anything
 * here is a new version, never an edit: seals already made are verified with the version they carry.
 */
final class CanonicalForm {

    static final int VERSION = 1;

    private static final DateTimeFormatter INSTANT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

    /** An entry as it is sealed: every field of ledger.entries. */
    record SealedEntry(
            UUID id,
            UUID organizationId,
            String kind,
            String description,
            int lineCount,
            Instant recordedAt,
            UUID recordedBy,
            String originType,
            UUID originId,
            UUID reverses,
            List<SealedLine> lines) {}

    /** A line as it is sealed: every field of ledger.entry_lines that the entry does not already say. */
    record SealedLine(int number, UUID accountId, String currency, String side, long amount) {}

    /** A seal's totals in one currency. */
    public record Total(String currency, long debits, long credits) {}

    /** What a seal's chained fingerprint covers. {@code totals} are sorted by currency. */
    record SealHeader(
            UUID organizationId,
            long number,
            byte[] previousSha256,
            Instant sealedAt,
            UUID sealedBy,
            int entryCount,
            int lineCount,
            UUID firstEntryId,
            UUID lastEntryId,
            List<Total> totals,
            byte[] entriesSha256) {}

    private CanonicalForm() {}

    static String entry(SealedEntry entry) {
        StringBuilder text = new StringBuilder(512);
        text.append("ledger-entry/").append(VERSION).append('\n');
        field(text, "id", entry.id());
        field(text, "organization", entry.organizationId());
        field(text, "kind", entry.kind());
        field(text, "description", json(entry.description()));
        field(text, "line_count", entry.lineCount());
        field(text, "recorded_at", INSTANT.format(entry.recordedAt()));
        field(text, "recorded_by", entry.recordedBy());
        field(text, "origin_type", entry.originType());
        field(text, "origin_id", entry.originId());
        field(text, "reverses", entry.reverses());
        for (SealedLine line : entry.lines()) {
            text.append("line=")
                    .append(line.number())
                    .append('|')
                    .append(line.accountId())
                    .append('|')
                    .append(line.currency())
                    .append('|')
                    .append(line.side())
                    .append('|')
                    .append(line.amount())
                    .append('\n');
        }
        return text.toString();
    }

    static String seal(SealHeader seal) {
        StringBuilder text = new StringBuilder(512);
        text.append("ledger-seal/").append(VERSION).append('\n');
        field(text, "organization", seal.organizationId());
        field(text, "number", seal.number());
        field(text, "previous", seal.previousSha256() == null ? null : hex(seal.previousSha256()));
        field(text, "sealed_at", INSTANT.format(seal.sealedAt()));
        field(text, "sealed_by", seal.sealedBy());
        field(text, "entry_count", seal.entryCount());
        field(text, "line_count", seal.lineCount());
        field(text, "first_entry", seal.firstEntryId());
        field(text, "last_entry", seal.lastEntryId());
        for (Total total : seal.totals()) {
            text.append("total=")
                    .append(total.currency())
                    .append('|')
                    .append(total.debits())
                    .append('|')
                    .append(total.credits())
                    .append('\n');
        }
        field(text, "entries_sha256", hex(seal.entriesSha256()));
        return text.toString();
    }

    static byte[] digest(String canonical) {
        return sha256(canonical.getBytes(StandardCharsets.UTF_8));
    }

    static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    static String hex(byte[] bytes) {
        return bytes == null ? null : HexFormat.of().formatHex(bytes);
    }

    private static void field(StringBuilder text, String name, Object value) {
        text.append(name).append('=');
        if (value != null) {
            text.append(value);
        }
        text.append('\n');
    }

    /** A JSON string literal: quotes, backslashes and control characters escaped, everything else as it is. */
    private static String json(String value) {
        StringBuilder text = new StringBuilder(value.length() + 2).append('"');
        for (int index = 0; index < value.length(); index++) {
            char c = value.charAt(index);
            switch (c) {
                case '"' -> text.append("\\\"");
                case '\\' -> text.append("\\\\");
                case '\n' -> text.append("\\n");
                case '\r' -> text.append("\\r");
                case '\t' -> text.append("\\t");
                default -> {
                    if (c < 0x20) {
                        text.append(String.format("\\u%04x", (int) c));
                    } else {
                        text.append(c);
                    }
                }
            }
        }
        return text.append('"').toString();
    }
}
