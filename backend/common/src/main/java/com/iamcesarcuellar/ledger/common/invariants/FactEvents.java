package com.iamcesarcuellar.ledger.common.invariants;

import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.OutboxStore;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The part of the rule of events that every module checks the same way (ADR 115): for each type of event, the facts of
 * its own schema that must have exactly one event of that type and those that may have at most one, against what the
 * outbox holds. A fact newer than the outbox's horizon must have its event; an older one may have lost it to the purge of
 * published events (ADR 70), so it is checked only for copies. An event whose fact the module does not have is counted as
 * unexplained.
 */
public final class FactEvents {

    /**
     * One type of event: the fields of its body that name the fact, joined by colons; the facts that must have exactly
     * one event, each with the instant it happened; and those that may have one, with no instant needed.
     */
    public record Expectation(
            String eventType, List<String> fields, Map<String, Instant> required, Set<String> optional) {

        public Expectation {
            fields = List.copyOf(fields);
            // In the order of the facts, so that which facts are named as examples does not change from one start to
            // the next.
            required = java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(required));
            optional = optional == null ? Set.of() : Set.copyOf(optional);
        }
    }

    private FactEvents() {}

    /**
     * Compares every expectation and gives the totals as figures: facts, events, missing, duplicated, unexplained, and the
     * facts older than their topic's events (which may have none).
     */
    public static Outcome check(
            OutboxStore outbox, UUID organizationId, CheckContext context, List<Expectation> expectations) {
        long facts = 0;
        long events = 0;
        long missing = 0;
        long duplicated = 0;
        long unexplained = 0;
        long beforeEvents = 0;
        List<String> examples = new ArrayList<>();
        Map<String, Instant> coverage = outbox.coverage();
        for (Expectation expectation : expectations) {
            Map<String, Long> counts = outbox.factCounts(organizationId, expectation.eventType(), expectation.fields());
            Instant since = EventCatalog.find(expectation.eventType())
                    .map(type -> coverage.get(type.topic().name()))
                    .orElse(null);
            for (Map.Entry<String, Instant> fact : expectation.required().entrySet()) {
                facts++;
                long found = counts.getOrDefault(fact.getKey(), 0L);
                boolean beforeTopic = since != null && fact.getValue().isBefore(since);
                if (beforeTopic) {
                    beforeEvents++;
                }
                if (found == 0 && !beforeTopic && !fact.getValue().isBefore(context.eventHorizon())) {
                    missing++;
                    note(examples, context, expectation.eventType() + ":" + fact.getKey());
                }
            }
            for (Map.Entry<String, Long> found : counts.entrySet()) {
                events += found.getValue();
                boolean known = expectation.required().containsKey(found.getKey())
                        || expectation.optional().contains(found.getKey());
                if (!known) {
                    unexplained += found.getValue();
                    note(examples, context, expectation.eventType() + ":" + found.getKey());
                } else if (found.getValue() > 1) {
                    duplicated += found.getValue() - 1;
                    note(examples, context, expectation.eventType() + ":" + found.getKey());
                }
            }
        }
        Map<String, Long> figures = new LinkedHashMap<>();
        figures.put("facts", facts);
        figures.put("events", events);
        figures.put("missing", missing);
        figures.put("duplicated", duplicated);
        figures.put("unexplained", unexplained);
        figures.put("factsBeforeTheirEvents", beforeEvents);
        return Outcome.of(missing == 0 && duplicated == 0 && unexplained == 0, figures, examples)
                .checkedSince(context.eventHorizon());
    }

    private static void note(List<String> examples, CheckContext context, String example) {
        if (examples.size() < context.exampleLimit()) {
            examples.add(example);
        }
    }
}
