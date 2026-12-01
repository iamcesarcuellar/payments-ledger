package com.iamcesarcuellar.ledger.reconciliation.internal;

import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.OutboxStore;
import com.iamcesarcuellar.ledger.common.invariants.FactEvents;
import com.iamcesarcuellar.ledger.common.invariants.FactEvents.Expectation;
import com.iamcesarcuellar.ledger.common.invariants.Invariant;
import com.iamcesarcuellar.ledger.common.invariants.InvariantCheck;
import com.iamcesarcuellar.ledger.common.invariants.Outcome;
import com.iamcesarcuellar.ledger.ledger.EntryOrigins;
import com.iamcesarcuellar.ledger.ledger.EntryOrigins.OriginEntry;
import com.iamcesarcuellar.ledger.reconciliation.internal.ProofService.Proof;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationParticipantRepository.Participant;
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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The reconciliation's part of the invariants (ADR 115): one event for every fact of a settlement file, a difference and
 * an adjustment; every approved adjustment has its entry, and every adjusting entry has its approved adjustment; and in an
 * organization enrolled in the reconciliation, what the proof of balance leaves unexplained is zero. It reads only the
 * reconciliation schema, the outbox through the common piece and the ledger through its public interfaces.
 */
@Configuration(proxyBeanMethods = false)
public class ReconciliationInvariants {

    static final String PART = "reconciliation";

    /** The field that names an adjustment in its events, and the name it had before version 1 was frozen (ADR 140). */
    private static final String ADJUSTMENT = "adjustmentId|resolutionId";

    @Bean
    InvariantCheck reconciliationEventsCheck(JdbcClient jdbc, OutboxStore outbox) {
        return InvariantCheck.of(Invariant.ONE_EVENT_PER_FACT, PART, (organizationId, context) -> {
            Map<String, Instant> received = new HashMap<>();
            Set<String> receivedMaybe = new HashSet<>();
            Map<String, Instant> rejected = new HashMap<>();
            Map<String, Instant> reconciled = new HashMap<>();
            jdbc.sql(
                            "SELECT id, status, received_at, reconciled_at FROM reconciliation.files WHERE organization_id = :organizationId")
                    .param("organizationId", organizationId)
                    .query((rs, row) -> {
                        String id = rs.getObject("id", UUID.class).toString();
                        String status = rs.getString("status");
                        if ("rejected".equals(status)) {
                            // Rejected on arrival, or kept waiting for the one before it and rejected then: received or
                            // not.
                            rejected.put(id, instant(rs, "received_at"));
                            receivedMaybe.add(id);
                        } else {
                            received.put(id, instant(rs, "received_at"));
                        }
                        if ("reconciled".equals(status)) {
                            reconciled.put(id, instant(rs, "reconciled_at"));
                        }
                        return null;
                    })
                    .list();
            Map<String, Instant> opened = new HashMap<>();
            Map<String, Instant> closed = new HashMap<>();
            jdbc.sql(
                            "SELECT id, status, opened_at, closed_at FROM reconciliation.differences WHERE organization_id = :organizationId")
                    .param("organizationId", organizationId)
                    .query((rs, row) -> {
                        String id = rs.getObject("id", UUID.class).toString();
                        opened.put(id, instant(rs, "opened_at"));
                        if ("closed".equals(rs.getString("status"))) {
                            closed.put(id, instant(rs, "closed_at"));
                        }
                        return null;
                    })
                    .list();
            Map<String, Instant> proposed = new HashMap<>();
            Map<String, Map<String, Instant>> decided = new HashMap<>();
            jdbc.sql("""
                            SELECT id, status, proposed_at, decided_at FROM reconciliation.resolutions
                            WHERE organization_id = :organizationId""")
                    .param("organizationId", organizationId)
                    .query((rs, row) -> {
                        String id = rs.getObject("id", UUID.class).toString();
                        proposed.put(id, instant(rs, "proposed_at"));
                        String status = rs.getString("status");
                        if (Set.of("approved", "rejected", "withdrawn").contains(status)) {
                            decided.computeIfAbsent(status, name -> new HashMap<>())
                                    .put(id, instant(rs, "decided_at"));
                        }
                        return null;
                    })
                    .list();
            List<Expectation> expectations = List.of(
                    new Expectation(
                            EventCatalog.SETTLEMENT_FILE_RECEIVED.name(), List.of("fileId"), received, receivedMaybe),
                    new Expectation(
                            EventCatalog.SETTLEMENT_FILE_REJECTED.name(), List.of("fileId"), rejected, Set.of()),
                    new Expectation(
                            EventCatalog.SETTLEMENT_FILE_RECONCILED.name(), List.of("fileId"), reconciled, Set.of()),
                    new Expectation(EventCatalog.DIFFERENCE_OPENED.name(), List.of("differenceId"), opened, Set.of()),
                    new Expectation(EventCatalog.DIFFERENCE_CLOSED.name(), List.of("differenceId"), closed, Set.of()),
                    // Events written before the field was renamed call the adjustment resolutionId (ADR 140).
                    new Expectation(EventCatalog.ADJUSTMENT_PROPOSED.name(), List.of(ADJUSTMENT), proposed, Set.of()),
                    new Expectation(
                            EventCatalog.ADJUSTMENT_APPROVED.name(),
                            List.of(ADJUSTMENT),
                            decided.getOrDefault("approved", Map.of()),
                            Set.of()),
                    new Expectation(
                            EventCatalog.ADJUSTMENT_REJECTED.name(),
                            List.of(ADJUSTMENT),
                            decided.getOrDefault("rejected", Map.of()),
                            Set.of()),
                    new Expectation(
                            EventCatalog.ADJUSTMENT_WITHDRAWN.name(),
                            List.of(ADJUSTMENT),
                            decided.getOrDefault("withdrawn", Map.of()),
                            Set.of()));
            return FactEvents.check(outbox, organizationId, context, expectations);
        });
    }

    @Bean
    InvariantCheck adjustmentEntriesCheck(JdbcClient jdbc, EntryOrigins ledger) {
        return InvariantCheck.of(Invariant.OPERATIONS_HAVE_ENTRIES, PART, (organizationId, context) -> {
            Map<UUID, UUID> claimed = new HashMap<>();
            List<String> examples = new ArrayList<>();
            long[] approved = {0};
            long[] missing = {0};
            jdbc.sql("""
                            SELECT id, entry_id FROM reconciliation.resolutions
                            WHERE organization_id = :organizationId AND status = 'approved'""")
                    .param("organizationId", organizationId)
                    .query((rs, row) -> {
                        approved[0]++;
                        UUID entry = rs.getObject("entry_id", UUID.class);
                        UUID id = rs.getObject("id", UUID.class);
                        if (entry == null) {
                            missing[0]++;
                            examples.add(id.toString());
                        } else {
                            claimed.put(entry, id);
                        }
                        return null;
                    })
                    .list();
            Map<UUID, UUID> recorded = new HashMap<>();
            for (OriginEntry entry : ledger.entriesFrom(organizationId, List.of("reconciliation_resolution"))) {
                recorded.put(entry.entryId(), entry.originId());
            }
            for (Map.Entry<UUID, UUID> claim : claimed.entrySet()) {
                if (!claim.getValue().equals(recorded.get(claim.getKey()))) {
                    missing[0]++;
                    examples.add(claim.getKey().toString());
                }
            }
            Set<UUID> unclaimed = new HashSet<>(recorded.keySet());
            unclaimed.removeAll(claimed.keySet());
            unclaimed.stream().map(UUID::toString).sorted().forEach(examples::add);
            Map<String, Long> figures = new LinkedHashMap<>();
            figures.put("operations", approved[0]);
            figures.put("entries", (long) recorded.size());
            figures.put("withoutEntry", missing[0]);
            figures.put("entriesWithoutOperation", (long) unclaimed.size());
            return Outcome.of(missing[0] == 0 && unclaimed.isEmpty(), figures, context.examples(examples));
        });
    }

    @Bean
    InvariantCheck reconciliationExplainedCheck(ReconciliationParticipantRepository participants, ProofService proofs) {
        return InvariantCheck.of(Invariant.RECONCILIATION_EXPLAINED, PART, (organizationId, context) -> {
            Optional<Participant> participant = participants.find(organizationId);
            Map<String, Long> figures = new LinkedHashMap<>();
            if (participant.isEmpty()) {
                figures.put("enrolled", 0L);
                return Outcome.holds(figures).withNote("not_enrolled");
            }
            Proof proof = proofs.current(participant.get());
            figures.put("enrolled", 1L);
            figures.put("ledgerBalance", proof.ledgerBalance());
            figures.put("closingBalance", proof.closingBalance());
            figures.put("inTransit", proof.inTransit());
            figures.put("openDifferences", proof.openCount());
            figures.put("openAmount", proof.openAmount());
            figures.put("unexplained", proof.unexplained());
            Outcome outcome = Outcome.of(
                    proof.unexplained() == 0,
                    figures,
                    proof.unexplained() == 0
                            ? List.of()
                            : List.of(participant.get().clearingAccount().toString()));
            return proof.hasFile() ? outcome : outcome.withNote("no_file_yet");
        });
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
