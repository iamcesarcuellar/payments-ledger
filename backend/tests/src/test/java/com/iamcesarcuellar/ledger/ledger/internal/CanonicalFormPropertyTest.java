package com.iamcesarcuellar.ledger.ledger.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Property;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The seals' canonical form (ADR 107): an entry's form is stable (the same entry always gives the same text and
 * digest), starts with its version, and is told apart from the form of the same entry with any one field changed, so a
 * description can never pass for another field or for a line. The verification over a real ledger is in SealsPropertyTest.
 */
@Tag("unit")
@Tag("properties")
class CanonicalFormPropertyTest {

    record Pair(CanonicalForm.SealedEntry entry, CanonicalForm.SealedEntry changed, String field) {
        @Override
        public String toString() {
            return "an entry and the same with its " + field + " changed: " + entry;
        }
    }

    @Test
    void theFormOfAnEntryIsStableAndAnyChangedFieldChangesIt() {
        Property.of("canonical form of an entry", CanonicalFormPropertyTest::pair)
                .cases(1000, 10000)
                .check(pair -> {
                    String form = CanonicalForm.entry(pair.entry());
                    assertThat(CanonicalForm.entry(pair.entry()))
                            .as("the same entry gives the same form")
                            .isEqualTo(form);
                    assertThat(form)
                            .startsWith("ledger-entry/" + CanonicalForm.VERSION + "\n")
                            .endsWith("\n");
                    assertThat(CanonicalForm.digest(form))
                            .hasSize(32)
                            .isEqualTo(CanonicalForm.digest(CanonicalForm.entry(pair.entry())));
                    assertThat(form.lines()
                                    .filter(line -> line.startsWith("line="))
                                    .count())
                            .as("one line of text per line")
                            .isEqualTo(pair.entry().lines().size());
                    assertThat(CanonicalForm.entry(pair.changed()))
                            .as("a change of the " + pair.field() + " changes the form")
                            .isNotEqualTo(form);
                    assertThat(CanonicalForm.digest(CanonicalForm.entry(pair.changed())))
                            .isNotEqualTo(CanonicalForm.digest(form));
                });
    }

    private static Pair pair(SplittableRandom random) {
        CanonicalForm.SealedEntry entry = entry(random);
        String field = Property.pick(
                random,
                List.of(
                        "id",
                        "organization",
                        "kind",
                        "description",
                        "line count",
                        "instant",
                        "actor",
                        "origin type",
                        "origin",
                        "reversed entry",
                        "line number",
                        "line account",
                        "line currency",
                        "line side",
                        "line amount",
                        "lines' order"));
        List<CanonicalForm.SealedLine> lines = new ArrayList<>(entry.lines());
        CanonicalForm.SealedLine first = lines.getFirst();
        CanonicalForm.SealedEntry changed = switch (field) {
            case "id" ->
                copy(
                        entry,
                        new UUID(entry.id().getMostSignificantBits(), entry.id().getLeastSignificantBits() + 1),
                        entry.organizationId(),
                        entry.kind(),
                        entry.description(),
                        entry.lineCount(),
                        entry.recordedAt(),
                        entry.recordedBy(),
                        entry.originType(),
                        entry.originId(),
                        entry.reverses(),
                        lines);
            case "organization" ->
                copy(
                        entry,
                        entry.id(),
                        UUID.randomUUID(),
                        entry.kind(),
                        entry.description(),
                        entry.lineCount(),
                        entry.recordedAt(),
                        entry.recordedBy(),
                        entry.originType(),
                        entry.originId(),
                        entry.reverses(),
                        lines);
            case "kind" ->
                copy(
                        entry,
                        entry.id(),
                        entry.organizationId(),
                        entry.kind().equals("manual") ? "reversal" : "manual",
                        entry.description(),
                        entry.lineCount(),
                        entry.recordedAt(),
                        entry.recordedBy(),
                        entry.originType(),
                        entry.originId(),
                        entry.reverses(),
                        lines);
            case "description" ->
                copy(
                        entry,
                        entry.id(),
                        entry.organizationId(),
                        entry.kind(),
                        entry.description() + "\nline=1|" + first.accountId(),
                        entry.lineCount(),
                        entry.recordedAt(),
                        entry.recordedBy(),
                        entry.originType(),
                        entry.originId(),
                        entry.reverses(),
                        lines);
            case "line count" ->
                copy(
                        entry,
                        entry.id(),
                        entry.organizationId(),
                        entry.kind(),
                        entry.description(),
                        entry.lineCount() + 1,
                        entry.recordedAt(),
                        entry.recordedBy(),
                        entry.originType(),
                        entry.originId(),
                        entry.reverses(),
                        lines);
            case "instant" ->
                copy(
                        entry,
                        entry.id(),
                        entry.organizationId(),
                        entry.kind(),
                        entry.description(),
                        entry.lineCount(),
                        entry.recordedAt().plusMillis(1),
                        entry.recordedBy(),
                        entry.originType(),
                        entry.originId(),
                        entry.reverses(),
                        lines);
            case "actor" ->
                copy(
                        entry,
                        entry.id(),
                        entry.organizationId(),
                        entry.kind(),
                        entry.description(),
                        entry.lineCount(),
                        entry.recordedAt(),
                        UUID.randomUUID(),
                        entry.originType(),
                        entry.originId(),
                        entry.reverses(),
                        lines);
            case "origin type" ->
                copy(
                        entry,
                        entry.id(),
                        entry.organizationId(),
                        entry.kind(),
                        entry.description(),
                        entry.lineCount(),
                        entry.recordedAt(),
                        entry.recordedBy(),
                        entry.originType() == null ? "hold" : null,
                        entry.originId(),
                        entry.reverses(),
                        lines);
            case "origin" ->
                copy(
                        entry,
                        entry.id(),
                        entry.organizationId(),
                        entry.kind(),
                        entry.description(),
                        entry.lineCount(),
                        entry.recordedAt(),
                        entry.recordedBy(),
                        entry.originType(),
                        entry.originId() == null ? UUID.randomUUID() : null,
                        entry.reverses(),
                        lines);
            case "reversed entry" ->
                copy(
                        entry,
                        entry.id(),
                        entry.organizationId(),
                        entry.kind(),
                        entry.description(),
                        entry.lineCount(),
                        entry.recordedAt(),
                        entry.recordedBy(),
                        entry.originType(),
                        entry.originId(),
                        entry.reverses() == null ? UUID.randomUUID() : null,
                        lines);
            case "lines' order" -> {
                List<CanonicalForm.SealedLine> swapped = new ArrayList<>(lines);
                swapped.set(
                        0,
                        new CanonicalForm.SealedLine(
                                lines.get(1).number(),
                                first.accountId(),
                                first.currency(),
                                first.side(),
                                first.amount()));
                swapped.set(
                        1,
                        new CanonicalForm.SealedLine(
                                first.number(),
                                lines.get(1).accountId(),
                                lines.get(1).currency(),
                                lines.get(1).side(),
                                lines.get(1).amount()));
                yield copy(
                        entry,
                        entry.id(),
                        entry.organizationId(),
                        entry.kind(),
                        entry.description(),
                        entry.lineCount(),
                        entry.recordedAt(),
                        entry.recordedBy(),
                        entry.originType(),
                        entry.originId(),
                        entry.reverses(),
                        swapped);
            }
            default -> {
                CanonicalForm.SealedLine line = switch (field) {
                    case "line number" ->
                        new CanonicalForm.SealedLine(
                                first.number() + 10, first.accountId(), first.currency(), first.side(), first.amount());
                    case "line account" ->
                        new CanonicalForm.SealedLine(
                                first.number(), UUID.randomUUID(), first.currency(), first.side(), first.amount());
                    case "line currency" ->
                        new CanonicalForm.SealedLine(
                                first.number(),
                                first.accountId(),
                                first.currency().equals("COP") ? "USD" : "COP",
                                first.side(),
                                first.amount());
                    case "line side" ->
                        new CanonicalForm.SealedLine(
                                first.number(),
                                first.accountId(),
                                first.currency(),
                                first.side().equals("debit") ? "credit" : "debit",
                                first.amount());
                    default ->
                        new CanonicalForm.SealedLine(
                                first.number(), first.accountId(), first.currency(), first.side(), first.amount() + 1);
                };
                List<CanonicalForm.SealedLine> changedLines = new ArrayList<>(lines);
                changedLines.set(0, line);
                yield copy(
                        entry,
                        entry.id(),
                        entry.organizationId(),
                        entry.kind(),
                        entry.description(),
                        entry.lineCount(),
                        entry.recordedAt(),
                        entry.recordedBy(),
                        entry.originType(),
                        entry.originId(),
                        entry.reverses(),
                        changedLines);
            }
        };
        return new Pair(entry, changed, field);
    }

    private static CanonicalForm.SealedEntry entry(SplittableRandom random) {
        List<CanonicalForm.SealedLine> lines = new ArrayList<>();
        int count = 2 + random.nextInt(8);
        for (int number = 1; number <= count; number++) {
            lines.add(new CanonicalForm.SealedLine(
                    number,
                    UUID.randomUUID(),
                    "COP",
                    number % 2 == 0 ? "credit" : "debit",
                    Property.between(random, 1L, 999_999_999_999_999L)));
        }
        boolean fromOperation = random.nextBoolean();
        return new CanonicalForm.SealedEntry(
                UUID.randomUUID(),
                UUID.randomUUID(),
                Property.pick(random, List.of("manual", "reversal", "incoming_payment", "hold_capture")),
                Property.pick(random, List.of("Purchase", "Café & \"pan\"", "Línea 1\nline=2", "|pipes|", "Ü 🙂")),
                count,
                Instant.ofEpochMilli(1_700_000_000_000L + random.nextLong(100_000_000_000L)),
                UUID.randomUUID(),
                fromOperation ? "incoming_payment" : null,
                fromOperation ? UUID.randomUUID() : null,
                random.nextInt(4) == 0 ? UUID.randomUUID() : null,
                lines);
    }

    private static CanonicalForm.SealedEntry copy(
            CanonicalForm.SealedEntry entry,
            UUID id,
            UUID organization,
            String kind,
            String description,
            int lineCount,
            Instant recordedAt,
            UUID recordedBy,
            String originType,
            UUID originId,
            UUID reverses,
            List<CanonicalForm.SealedLine> lines) {
        return new CanonicalForm.SealedEntry(
                id,
                organization,
                kind,
                description,
                lineCount,
                recordedAt,
                recordedBy,
                originType,
                originId,
                reverses,
                lines);
    }
}
