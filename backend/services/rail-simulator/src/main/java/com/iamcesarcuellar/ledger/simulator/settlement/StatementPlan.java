package com.iamcesarcuellar.ledger.simulator.settlement;

import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Request;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Settlement;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.StatementLine;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What goes into one participant's file, decided from the data alone (ADR 97): the same settlements and the same request
 * give the same lines and the same differences.
 *
 * <ul>
 *   <li><b>Candidates.</b> The settlements of the file's date, in ascending order of their reference (the rail's
 *       transaction identifier of a transfer, the participant's identifier of a return). The late lines of the file
 *       before are carried, and never take a difference again.</li>
 *   <li><b>Choice.</b> The kinds are served in this order: omitted, late, altered, duplicate; each takes the first
 *       candidates not taken yet, omitted and late only transfers (credits), altered and duplicate any line. No line
 *       takes two. What finds no line left is recorded as not applied, with that reason.</li>
 *   <li><b>Altered</b> lines carry the settled amount plus a tenth of it (at least one centavo), alternating with minus a
 *       tenth (plus when minus would leave nothing), in the order they were taken. <b>Duplicates</b> appear twice, the
 *       copy right after the line. <b>Phantoms</b> are transfers the participant never received: COP 10,000 plus COP
 *       1,000 for each one before it, with a transaction identifier derived from the participant, the date and their
 *       place, at the end of the file.</li>
 *   <li><b>Order of the lines.</b> By settlement instant, then reference; the phantoms last.</li>
 * </ul>
 */
final class StatementPlan {

    static final String OMITTED = "omitted";
    static final String PHANTOM = "phantom";
    static final String ALTERED = "altered";
    static final String DUPLICATE = "duplicate";
    static final String LATE = "late";
    static final List<String> KINDS = List.of(OMITTED, PHANTOM, ALTERED, DUPLICATE, LATE);

    static final String NO_LINE_LEFT = "No line was left for it in this file.";

    /** A difference about to be written, before the file's identifier is known. */
    record PlannedDifference(
            String kind,
            boolean applied,
            String reference,
            UUID settlementId,
            String direction,
            Long settledAmount,
            Long fileAmount,
            Integer lineNo,
            String note) {}

    private final List<StatementLine> lines;
    private final List<PlannedDifference> differences;

    private StatementPlan(List<StatementLine> lines, List<PlannedDifference> differences) {
        this.lines = lines;
        this.differences = differences;
    }

    List<StatementLine> lines() {
        return lines;
    }

    List<PlannedDifference> differences() {
        return differences;
    }

    static StatementPlan of(
            String participantId,
            LocalDate date,
            Instant cut,
            List<Settlement> ofTheDay,
            List<Settlement> carried,
            Request request) {
        List<Settlement> candidates = new ArrayList<>(ofTheDay);
        candidates.sort(Comparator.comparing(Settlement::reference).thenComparing(Settlement::id));
        Set<UUID> taken = new HashSet<>();
        Map<UUID, String> chosen = new HashMap<>();
        List<PlannedDifference> differences = new ArrayList<>();

        List<Settlement> omitted = take(candidates, taken, request.omitted(), true);
        List<Settlement> late = take(candidates, taken, request.late(), true);
        List<Settlement> altered = take(candidates, taken, request.altered(), false);
        List<Settlement> duplicated = take(candidates, taken, request.duplicate(), false);
        omitted.forEach(settlement -> chosen.put(settlement.id(), OMITTED));
        late.forEach(settlement -> chosen.put(settlement.id(), LATE));
        Map<UUID, Long> alteredAmounts = new HashMap<>();
        for (int index = 0; index < altered.size(); index++) {
            Settlement settlement = altered.get(index);
            alteredAmounts.put(settlement.id(), altered(settlement.amount(), index));
        }
        Set<UUID> duplicates = new HashSet<>();
        duplicated.forEach(settlement -> duplicates.add(settlement.id()));

        // The lines: what the day settled less what is held back, plus what the file before held back.
        List<Settlement> included = new ArrayList<>(carried);
        for (Settlement settlement : candidates) {
            if (!chosen.containsKey(settlement.id())) {
                included.add(settlement);
            }
        }
        included.sort(Comparator.comparing(Settlement::settledAt)
                .thenComparing(Settlement::reference)
                .thenComparing(Settlement::id));
        List<StatementLine> lines = new ArrayList<>();
        Map<UUID, Integer> lineOf = new HashMap<>();
        Map<UUID, Integer> copyOf = new HashMap<>();
        for (Settlement settlement : included) {
            long amount = alteredAmounts.getOrDefault(settlement.id(), settlement.amount());
            lines.add(line(lines.size() + 1, settlement, amount, false));
            lineOf.put(settlement.id(), lines.size());
            if (duplicates.contains(settlement.id())) {
                lines.add(line(lines.size() + 1, settlement, settlement.amount(), true));
                copyOf.put(settlement.id(), lines.size());
            }
        }
        for (int index = 0; index < request.phantom(); index++) {
            long amount = 1_000_000L + 100_000L * index;
            String reference = UUID.nameUUIDFromBytes(
                            ("phantom:" + participantId + ":" + date + ":" + index).getBytes(StandardCharsets.UTF_8))
                    .toString();
            String endToEnd = String.format(
                    Locale.ROOT, "SIMPHANTOM%s%02d", date.toString().replace("-", ""), index + 1);
            lines.add(new StatementLine(
                    lines.size() + 1, null, false, "transfer", "credit", amount, reference, endToEnd, null, date, cut));
            differences.add(
                    new PlannedDifference(PHANTOM, true, reference, null, "credit", null, amount, lines.size(), null));
        }

        for (Settlement settlement : omitted) {
            differences.add(applied(OMITTED, settlement, null, null));
        }
        for (Settlement settlement : late) {
            differences.add(applied(LATE, settlement, null, null));
        }
        for (Settlement settlement : altered) {
            differences.add(
                    applied(ALTERED, settlement, alteredAmounts.get(settlement.id()), lineOf.get(settlement.id())));
        }
        for (Settlement settlement : duplicated) {
            differences.add(applied(DUPLICATE, settlement, settlement.amount(), copyOf.get(settlement.id())));
        }
        notApplied(differences, OMITTED, request.omitted() - omitted.size());
        notApplied(differences, LATE, request.late() - late.size());
        notApplied(differences, ALTERED, request.altered() - altered.size());
        notApplied(differences, DUPLICATE, request.duplicate() - duplicated.size());
        return new StatementPlan(List.copyOf(lines), List.copyOf(differences));
    }

    /** The first {@code count} candidates not taken yet; transfers only when {@code creditsOnly}. */
    private static List<Settlement> take(List<Settlement> candidates, Set<UUID> taken, int count, boolean creditsOnly) {
        List<Settlement> found = new ArrayList<>();
        for (Settlement candidate : candidates) {
            if (found.size() == count) {
                break;
            }
            if (taken.contains(candidate.id()) || (creditsOnly && !candidate.isCredit())) {
                continue;
            }
            taken.add(candidate.id());
            found.add(candidate);
        }
        return found;
    }

    /** A tenth more for the first, third, ... line altered, a tenth less for the second, fourth, ...; never below one. */
    static long altered(long amount, int index) {
        long delta = Math.max(1, amount / 10);
        long lower = amount - delta;
        long higher = Math.min(999_999_999_999_999L, amount + delta);
        return index % 2 == 1 && lower >= 1 ? lower : higher;
    }

    private static StatementLine line(int number, Settlement settlement, long amount, boolean copy) {
        return new StatementLine(
                number,
                settlement.id(),
                copy,
                settlement.kind(),
                settlement.direction(),
                amount,
                settlement.reference(),
                settlement.endToEndId(),
                settlement.originalTransactionId(),
                settlement.settlementDate(),
                settlement.settledAt());
    }

    private static PlannedDifference applied(String kind, Settlement settlement, Long fileAmount, Integer lineNo) {
        return new PlannedDifference(
                kind,
                true,
                settlement.reference(),
                settlement.id(),
                settlement.direction(),
                settlement.amount(),
                fileAmount,
                lineNo,
                null);
    }

    private static void notApplied(List<PlannedDifference> differences, String kind, int missing) {
        for (int index = 0; index < missing; index++) {
            differences.add(new PlannedDifference(kind, false, null, null, null, null, null, null, NO_LINE_LEFT));
        }
    }
}
