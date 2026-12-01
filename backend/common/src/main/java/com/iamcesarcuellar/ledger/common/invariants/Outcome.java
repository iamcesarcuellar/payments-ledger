package com.iamcesarcuellar.ledger.common.invariants;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What one check found: its status, the numbers it compared (integers by name, such as {@code lines} and
 * {@code movements}), identifiers of what does not meet the rule (never data about people, and at most
 * {@link CheckContext#exampleLimit()}), and, when it cannot be evaluated now, the reason as a code. {@code note} is a code
 * that qualifies a result that holds (such as {@code not_enrolled}); {@code checkedSince} is set by a rule that checks
 * strictly only the facts since an instant, and loosely the older ones.
 */
public record Outcome(
        InvariantStatus status,
        Map<String, Long> figures,
        List<String> examples,
        String reason,
        String note,
        Instant checkedSince) {

    public Outcome {
        figures = figures == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(figures));
        examples = examples == null ? List.of() : List.copyOf(examples);
    }

    public static Outcome holds(Map<String, Long> figures) {
        return new Outcome(InvariantStatus.HOLDS, figures, List.of(), null, null, null);
    }

    public static Outcome fails(Map<String, Long> figures, List<String> examples) {
        return new Outcome(InvariantStatus.FAILS, figures, examples, null, null, null);
    }

    public static Outcome notEvaluable(String reason, Map<String, Long> figures) {
        return new Outcome(InvariantStatus.NOT_EVALUABLE, figures, List.of(), reason, null, null);
    }

    /** Holds when nothing was found, fails with the examples otherwise. */
    public static Outcome of(boolean holds, Map<String, Long> figures, List<String> examples) {
        return holds ? holds(figures) : fails(figures, examples);
    }

    public Outcome withNote(String code) {
        return new Outcome(status, figures, examples, reason, code, checkedSince);
    }

    public Outcome checkedSince(Instant since) {
        return new Outcome(status, figures, examples, reason, note, since);
    }

    /** Joins the parts of one rule: the worst status, each part's figures under its name, every example, every reason. */
    static Outcome join(Map<String, Outcome> parts, int exampleLimit) {
        InvariantStatus status = InvariantStatus.HOLDS;
        Map<String, Long> figures = new LinkedHashMap<>();
        List<String> examples = new ArrayList<>();
        List<String> reasons = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        Instant since = null;
        boolean prefix = parts.size() > 1;
        for (Map.Entry<String, Outcome> part : parts.entrySet()) {
            Outcome outcome = part.getValue();
            status = status.worse(outcome.status());
            outcome.figures().forEach((name, value) -> figures.put(prefix ? part.getKey() + "." + name : name, value));
            for (String example : outcome.examples()) {
                if (examples.size() < exampleLimit) {
                    examples.add(example);
                }
            }
            if (outcome.reason() != null && !reasons.contains(outcome.reason())) {
                reasons.add(outcome.reason());
            }
            if (outcome.note() != null && !notes.contains(outcome.note())) {
                notes.add(outcome.note());
            }
            if (outcome.checkedSince() != null
                    && (since == null || outcome.checkedSince().isAfter(since))) {
                since = outcome.checkedSince();
            }
        }
        String reason =
                status == InvariantStatus.NOT_EVALUABLE && !reasons.isEmpty() ? String.join(",", reasons) : null;
        String note = notes.isEmpty() ? null : String.join(",", notes);
        return new Outcome(
                status, figures, status == InvariantStatus.FAILS ? examples : List.of(), reason, note, since);
    }
}
