package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.OutboxStore;
import com.iamcesarcuellar.ledger.common.invariants.FactEvents;
import com.iamcesarcuellar.ledger.common.invariants.FactEvents.Expectation;
import com.iamcesarcuellar.ledger.common.invariants.Invariant;
import com.iamcesarcuellar.ledger.common.invariants.InvariantCheck;
import com.iamcesarcuellar.ledger.common.invariants.Outcome;
import com.iamcesarcuellar.ledger.ledger.EntryOrigins;
import com.iamcesarcuellar.ledger.ledger.EntryOrigins.CaptureEntry;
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
 * The payments module's part of the invariants (ADR 115): one event for every step of a payment, a return and a refund;
 * and every payment, return and refund that moved money has its entry, and every entry the ledger says comes from one of
 * them has it. It reads only the payments schema, the outbox through the common piece, and the ledger's entries through
 * its public interface, in the evaluation's snapshot.
 */
@Configuration(proxyBeanMethods = false)
public class PaymentInvariants {

    static final String PART = "payments";

    private record PaymentRow(
            UUID id,
            String status,
            Instant decidedAt,
            Instant settledAt,
            Instant failedAt,
            Instant returnedAt,
            String returnedFrom,
            UUID entryId) {}

    private record StepRow(
            UUID id,
            UUID paymentId,
            String status,
            Instant requestedAt,
            Instant resolvedAt,
            UUID holdId,
            UUID entryId,
            UUID chargesEntryId,
            String fromStatus,
            long chargesAmount) {}

    @Bean
    InvariantCheck paymentEventsCheck(JdbcClient jdbc, OutboxStore outbox) {
        return InvariantCheck.of(Invariant.ONE_EVENT_PER_FACT, PART, (organizationId, context) -> {
            Map<String, Map<String, Instant>> required = new HashMap<>();
            for (PaymentRow payment : payments(jdbc, organizationId)) {
                String id = payment.id().toString();
                if (!"received".equals(payment.status())) {
                    put(
                            required,
                            "rejected".equals(payment.status())
                                    ? EventCatalog.PAYMENT_REJECTED.name()
                                    : EventCatalog.PAYMENT_ACCEPTED.name(),
                            id,
                            payment.decidedAt());
                }
                String settledAs = "returned".equals(payment.status()) ? payment.returnedFrom() : payment.status();
                if ("completed".equals(settledAs)) {
                    put(required, EventCatalog.PAYMENT_COMPLETED.name(), id, payment.settledAt());
                } else if ("unapplied".equals(settledAs)) {
                    put(required, EventCatalog.PAYMENT_UNAPPLIED.name(), id, payment.settledAt());
                }
                if ("failed".equals(payment.status())) {
                    put(required, EventCatalog.PAYMENT_FAILED.name(), id, payment.failedAt());
                }
                if ("returned".equals(payment.status())) {
                    put(required, EventCatalog.PAYMENT_RETURNED.name(), id, payment.returnedAt());
                }
            }
            for (StepRow step : returns(jdbc, organizationId)) {
                steps(
                        required,
                        step,
                        EventCatalog.PAYMENT_RETURN_REQUESTED.name(),
                        EventCatalog.PAYMENT_RETURN_COMPLETED.name(),
                        EventCatalog.PAYMENT_RETURN_REJECTED.name());
            }
            for (StepRow step : refunds(jdbc, organizationId)) {
                steps(
                        required,
                        step,
                        EventCatalog.REFUND_REQUESTED.name(),
                        EventCatalog.REFUND_COMPLETED.name(),
                        EventCatalog.REFUND_REJECTED.name());
            }
            List<Expectation> expectations = new ArrayList<>();
            for (EventCatalog.EventType type : List.of(
                    EventCatalog.PAYMENT_ACCEPTED,
                    EventCatalog.PAYMENT_REJECTED,
                    EventCatalog.PAYMENT_COMPLETED,
                    EventCatalog.PAYMENT_UNAPPLIED,
                    EventCatalog.PAYMENT_FAILED,
                    EventCatalog.PAYMENT_RETURNED)) {
                expectations.add(new Expectation(
                        type.name(), List.of("paymentId"), required.getOrDefault(type.name(), Map.of()), Set.of()));
            }
            for (EventCatalog.EventType type : List.of(
                    EventCatalog.PAYMENT_RETURN_REQUESTED,
                    EventCatalog.PAYMENT_RETURN_COMPLETED,
                    EventCatalog.PAYMENT_RETURN_REJECTED)) {
                expectations.add(new Expectation(
                        type.name(), List.of("returnId"), required.getOrDefault(type.name(), Map.of()), Set.of()));
            }
            for (EventCatalog.EventType type : List.of(
                    EventCatalog.REFUND_REQUESTED, EventCatalog.REFUND_COMPLETED, EventCatalog.REFUND_REJECTED)) {
                expectations.add(new Expectation(
                        type.name(), List.of("refundId"), required.getOrDefault(type.name(), Map.of()), Set.of()));
            }
            return FactEvents.check(outbox, organizationId, context, expectations);
        });
    }

    @Bean
    InvariantCheck paymentEntriesCheck(JdbcClient jdbc, EntryOrigins ledger) {
        return InvariantCheck.of(Invariant.OPERATIONS_HAVE_ENTRIES, PART, (organizationId, context) -> {
            // What each operation says its entries are: entry -> the operation and the kind of link.
            Map<UUID, String> claimed = new HashMap<>();
            List<String> withoutEntry = new ArrayList<>();
            long operations = 0;
            for (PaymentRow payment : payments(jdbc, organizationId)) {
                if (Set.of("completed", "unapplied", "returned").contains(payment.status())) {
                    operations++;
                    if (payment.entryId() == null) {
                        withoutEntry.add(payment.id().toString());
                    } else {
                        claimed.put(payment.entryId(), "incoming_payment:" + payment.id());
                    }
                }
            }
            for (StepRow step : returns(jdbc, organizationId)) {
                if (!"completed".equals(step.status())) {
                    continue;
                }
                operations++;
                boolean needsEntry = step.holdId() != null || "unapplied".equals(step.fromStatus());
                if (needsEntry) {
                    if (step.entryId() == null) {
                        withoutEntry.add(step.id().toString());
                    } else {
                        claimed.put(
                                step.entryId(),
                                step.holdId() != null ? "hold:" + step.holdId() : "payment_return:" + step.id());
                    }
                }
                if (step.chargesAmount() > 0) {
                    if (step.chargesEntryId() == null) {
                        withoutEntry.add(step.id().toString());
                    } else {
                        claimed.put(step.chargesEntryId(), "payment_return:" + step.id());
                    }
                }
            }
            for (StepRow step : refunds(jdbc, organizationId)) {
                if (!"completed".equals(step.status())) {
                    continue;
                }
                operations++;
                if (step.entryId() == null) {
                    withoutEntry.add(step.id().toString());
                } else {
                    claimed.put(step.entryId(), "hold:" + step.holdId());
                }
            }
            // What the ledger says: entries from payments and returns, and captures of the holds of returns and
            // refunds.
            Map<UUID, String> recorded = new HashMap<>();
            for (OriginEntry entry :
                    ledger.entriesFrom(organizationId, List.of("incoming_payment", "payment_return"))) {
                recorded.put(entry.entryId(), entry.originType() + ":" + entry.originId());
            }
            for (CaptureEntry capture :
                    ledger.capturesOfHoldsFrom(organizationId, List.of("payment_return", "payment_refund"))) {
                recorded.put(capture.entryId(), "hold:" + capture.holdId());
            }
            return compare(operations, claimed, recorded, withoutEntry, context.exampleLimit());
        });
    }

    /** Joins what the operations claim and what the ledger records: entries missing, and entries no operation claims. */
    static Outcome compare(
            long operations,
            Map<UUID, String> claimed,
            Map<UUID, String> recorded,
            List<String> withoutEntry,
            int exampleLimit) {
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
        return Outcome.of(
                missing == 0 && unclaimed.isEmpty(),
                figures,
                examples.size() > exampleLimit ? examples.subList(0, exampleLimit) : examples);
    }

    private static void steps(
            Map<String, Map<String, Instant>> required,
            StepRow step,
            String requested,
            String completed,
            String rejected) {
        String id = step.id().toString();
        put(required, requested, id, step.requestedAt());
        if ("completed".equals(step.status())) {
            put(required, completed, id, step.resolvedAt());
        } else if ("rejected".equals(step.status())) {
            put(required, rejected, id, step.resolvedAt());
        }
    }

    private static void put(Map<String, Map<String, Instant>> required, String type, String id, Instant at) {
        required.computeIfAbsent(type, name -> new HashMap<>()).put(id, at == null ? Instant.EPOCH : at);
    }

    private static List<PaymentRow> payments(JdbcClient jdbc, UUID organizationId) {
        return jdbc.sql("""
                        SELECT p.id, p.status, p.decided_at, p.settled_at, p.failed_at, p.returned_at, p.entry_id,
                               (SELECT r.from_status FROM payments.payment_returns r
                                WHERE r.payment_id = p.id AND r.status = 'completed' LIMIT 1) AS returned_from
                        FROM payments.incoming_payments p WHERE p.organization_id = :organizationId""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new PaymentRow(
                        rs.getObject("id", UUID.class),
                        rs.getString("status"),
                        instant(rs, "decided_at"),
                        instant(rs, "settled_at"),
                        instant(rs, "failed_at"),
                        instant(rs, "returned_at"),
                        rs.getString("returned_from"),
                        rs.getObject("entry_id", UUID.class)))
                .list();
    }

    private static List<StepRow> returns(JdbcClient jdbc, UUID organizationId) {
        return jdbc.sql("""
                        SELECT id, payment_id, status, requested_at, resolved_at, hold_id, entry_id, charges_entry_id,
                               from_status, charges_amount
                        FROM payments.payment_returns WHERE organization_id = :organizationId""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new StepRow(
                        rs.getObject("id", UUID.class),
                        rs.getObject("payment_id", UUID.class),
                        rs.getString("status"),
                        instant(rs, "requested_at"),
                        instant(rs, "resolved_at"),
                        rs.getObject("hold_id", UUID.class),
                        rs.getObject("entry_id", UUID.class),
                        rs.getObject("charges_entry_id", UUID.class),
                        rs.getString("from_status"),
                        rs.getLong("charges_amount")))
                .list();
    }

    private static List<StepRow> refunds(JdbcClient jdbc, UUID organizationId) {
        return jdbc.sql("""
                        SELECT id, payment_id, status, requested_at, resolved_at, hold_id, entry_id
                        FROM payments.payment_refunds WHERE organization_id = :organizationId""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new StepRow(
                        rs.getObject("id", UUID.class),
                        rs.getObject("payment_id", UUID.class),
                        rs.getString("status"),
                        instant(rs, "requested_at"),
                        instant(rs, "resolved_at"),
                        rs.getObject("hold_id", UUID.class),
                        rs.getObject("entry_id", UUID.class),
                        null,
                        null,
                        0))
                .list();
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
