package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.OutboxStore;
import com.iamcesarcuellar.ledger.common.invariants.FactEvents;
import com.iamcesarcuellar.ledger.common.invariants.FactEvents.Expectation;
import com.iamcesarcuellar.ledger.common.invariants.Invariant;
import com.iamcesarcuellar.ledger.common.invariants.InvariantCheck;
import com.iamcesarcuellar.ledger.common.invariants.Outcome;
import com.iamcesarcuellar.ledger.ledger.EntryOrigins;
import com.iamcesarcuellar.ledger.ledger.EntryOrigins.OriginEntry;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The payouts module's part of the invariants (ADR 115): one event for every step of a payout (requested, cancelled,
 * batched, sent, paid, rejected, returned); and every step that moves money has its entry of its kind, and every entry the
 * ledger says comes from a payout is the entry of one of its steps. It reads only the payouts schema, the outbox through
 * the common piece and the ledger's entries through its public interface, in the evaluation's snapshot.
 */
@Configuration(proxyBeanMethods = false)
public class PayoutInvariants {

    static final String PART = "payouts";

    private record PayoutRow(UUID id, Map<String, Instant> steps, Map<String, UUID> entries) {}

    @Bean
    InvariantCheck payoutEventsCheck(JdbcClient jdbc, OutboxStore outbox) {
        return InvariantCheck.of(Invariant.ONE_EVENT_PER_FACT, PART, (organizationId, context) -> {
            Map<String, Map<String, Instant>> required = new HashMap<>();
            for (PayoutRow payout : payouts(jdbc, organizationId)) {
                payout.steps()
                        .forEach((type, at) -> required.computeIfAbsent(type, name -> new HashMap<>())
                                .put(payout.id().toString(), at));
            }
            List<Expectation> expectations = new ArrayList<>();
            for (EventCatalog.EventType type : List.of(
                    EventCatalog.PAYOUT_REQUESTED,
                    EventCatalog.PAYOUT_CANCELLED,
                    EventCatalog.PAYOUT_BATCHED,
                    EventCatalog.PAYOUT_SENT,
                    EventCatalog.PAYOUT_PAID,
                    EventCatalog.PAYOUT_REJECTED,
                    EventCatalog.PAYOUT_RETURNED)) {
                expectations.add(new Expectation(
                        type.name(), List.of("payoutId"), required.getOrDefault(type.name(), Map.of()), Set.of()));
            }
            return FactEvents.check(outbox, organizationId, context, expectations);
        });
    }

    @Bean
    InvariantCheck payoutEntriesCheck(JdbcClient jdbc, EntryOrigins ledger) {
        return InvariantCheck.of(Invariant.OPERATIONS_HAVE_ENTRIES, PART, (organizationId, context) -> {
            Map<UUID, String> claimed = new HashMap<>();
            List<String> withoutEntry = new ArrayList<>();
            long operations = 0;
            for (PayoutRow payout : payouts(jdbc, organizationId)) {
                operations++;
                for (Map.Entry<String, UUID> step : payout.entries().entrySet()) {
                    if (step.getValue() == null) {
                        withoutEntry.add(payout.id().toString());
                    } else {
                        claimed.put(step.getValue(), step.getKey() + ":" + payout.id());
                    }
                }
            }
            Map<UUID, String> recorded = new HashMap<>();
            for (OriginEntry entry : ledger.entriesFrom(organizationId, List.of("payout"))) {
                recorded.put(entry.entryId(), entry.kind() + ":" + entry.originId());
            }
            List<String> examples = new ArrayList<>(withoutEntry);
            long missing = withoutEntry.size();
            for (Map.Entry<UUID, String> claim : claimed.entrySet()) {
                if (!claim.getValue().equals(recorded.get(claim.getKey()))) {
                    missing++;
                    examples.add(claim.getKey().toString());
                }
            }
            Set<UUID> unclaimed = new HashSet<>(recorded.keySet());
            unclaimed.removeAll(claimed.keySet());
            unclaimed.stream().map(UUID::toString).sorted().forEach(examples::add);
            Map<String, Long> figures = new LinkedHashMap<>();
            figures.put("operations", operations);
            figures.put("entries", (long) recorded.size());
            figures.put("withoutEntry", missing);
            figures.put("entriesWithoutOperation", (long) unclaimed.size());
            return Outcome.of(missing == 0 && unclaimed.isEmpty(), figures, context.examples(examples));
        });
    }

    /** Each payout with the instant of every step it took and the entry each step that moves money must have. */
    private static List<PayoutRow> payouts(JdbcClient jdbc, UUID organizationId) {
        return jdbc.sql("""
                        SELECT id, requested_at, cancelled_at, batched_at, sent_at, paid_at, rejected_at, returned_at,
                               request_entry_id, cancellation_entry_id, settlement_entry_id, rejection_entry_id, return_entry_id
                        FROM payouts.payouts WHERE organization_id = :organizationId""")
                .param("organizationId", organizationId)
                .query((rs, row) -> {
                    Map<String, Instant> steps = new LinkedHashMap<>();
                    Map<String, UUID> entries = new LinkedHashMap<>();
                    steps.put(EventCatalog.PAYOUT_REQUESTED.name(), instant(rs, "requested_at"));
                    entries.put("payout_request", rs.getObject("request_entry_id", UUID.class));
                    step(
                            rs,
                            steps,
                            entries,
                            "cancelled_at",
                            EventCatalog.PAYOUT_CANCELLED.name(),
                            "cancellation_entry_id",
                            "payout_cancellation");
                    step(rs, steps, null, "batched_at", EventCatalog.PAYOUT_BATCHED.name(), null, null);
                    step(rs, steps, null, "sent_at", EventCatalog.PAYOUT_SENT.name(), null, null);
                    step(
                            rs,
                            steps,
                            entries,
                            "paid_at",
                            EventCatalog.PAYOUT_PAID.name(),
                            "settlement_entry_id",
                            "payout_settlement");
                    step(
                            rs,
                            steps,
                            entries,
                            "rejected_at",
                            EventCatalog.PAYOUT_REJECTED.name(),
                            "rejection_entry_id",
                            "payout_rejection");
                    step(
                            rs,
                            steps,
                            entries,
                            "returned_at",
                            EventCatalog.PAYOUT_RETURNED.name(),
                            "return_entry_id",
                            "payout_return");
                    return new PayoutRow(rs.getObject("id", UUID.class), steps, entries);
                })
                .list();
    }

    private static void step(
            ResultSet rs,
            Map<String, Instant> steps,
            Map<String, UUID> entries,
            String column,
            String type,
            String entryColumn,
            String kind)
            throws SQLException {
        Instant at = instant(rs, column);
        if (at == null) {
            return;
        }
        steps.put(type, at);
        if (entries != null) {
            entries.put(kind, rs.getObject(entryColumn, UUID.class));
        }
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
