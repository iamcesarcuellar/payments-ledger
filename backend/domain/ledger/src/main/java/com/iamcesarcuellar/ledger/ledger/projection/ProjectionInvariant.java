package com.iamcesarcuellar.ledger.ledger.projection;

import com.iamcesarcuellar.ledger.common.events.ConsumerLagStore;
import com.iamcesarcuellar.ledger.common.events.ConsumerLagStore.PartitionLag;
import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.OutboxStore;
import com.iamcesarcuellar.ledger.common.invariants.CheckContext;
import com.iamcesarcuellar.ledger.common.invariants.Invariant;
import com.iamcesarcuellar.ledger.common.invariants.InvariantCheck;
import com.iamcesarcuellar.ledger.common.invariants.Outcome;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Once the projection has caught up, its movements are the ledger's lines, account by account (ADR 115). The projection is
 * behind by design: a line reaches it through the outbox, Kafka and its consumer. So a movement that is not a line, or
 * differs from its line, is always a failure; a line the projection does not show yet is a failure only when nothing of
 * the organization is still on its way: no movement unpublished in the outbox, none published after the consumer's lag was
 * last measured, that measurement fresh and at zero, nothing waiting in its retry topics. Otherwise the rule cannot be
 * evaluated now, and says why. An event in the consumer's failed topic is not on its way: until it is reprocessed, the line
 * it carries is missing, and the rule fails. A projection being rebuilt cannot be evaluated either.
 */
@Component
public class ProjectionInvariant implements InvariantCheck {

    private final JdbcClient jdbc;
    private final MovementRepository movements;
    private final ConsumerLagStore lags;
    private final OutboxStore outbox;
    private final Duration staleAfter;

    public ProjectionInvariant(
            JdbcClient jdbc,
            MovementRepository movements,
            ConsumerLagStore lags,
            OutboxStore outbox,
            @Value("${ledger.health.stale-after:PT1M}") Duration staleAfter) {
        this.jdbc = jdbc;
        this.movements = movements;
        this.lags = lags;
        this.outbox = outbox;
        this.staleAfter = staleAfter;
    }

    @Override
    public Invariant invariant() {
        return Invariant.PROJECTION_MATCHES_LEDGER;
    }

    @Override
    public String part() {
        return "ledger";
    }

    @Override
    public Outcome check(UUID organizationId, CheckContext context) {
        MovementRepository.State state = movements.state();
        Map<String, Long> figures = new LinkedHashMap<>();
        figures.put("generation", (long) state.generation());
        if (state.rebuilding()) {
            return Outcome.notEvaluable("projection_rebuilding", figures);
        }
        long[] counts = jdbc.sql("""
                        SELECT (SELECT count(*) FROM ledger.entry_lines WHERE organization_id = :organizationId) AS lines,
                               (SELECT count(*) FROM ledger.movements WHERE organization_id = :organizationId) AS movements,
                               (SELECT count(*) FROM ledger.entry_lines l WHERE l.organization_id = :organizationId
                                   AND NOT EXISTS (SELECT 1 FROM ledger.movements m
                                                   WHERE m.entry_id = l.entry_id AND m.line_no = l.line_no)) AS missing,
                               (SELECT count(*) FROM ledger.movements m WHERE m.organization_id = :organizationId
                                   AND NOT EXISTS (SELECT 1 FROM ledger.entry_lines l
                                                   WHERE l.entry_id = m.entry_id AND l.line_no = m.line_no)) AS extra,
                               (SELECT count(*) FROM ledger.entry_lines l
                                   JOIN ledger.movements m ON m.entry_id = l.entry_id AND m.line_no = l.line_no
                                   WHERE l.organization_id = :organizationId
                                       AND (m.organization_id, m.account_id, m.side, m.amount, m.currency)
                                           IS DISTINCT FROM (l.organization_id, l.account_id, l.side, l.amount, l.currency))
                                   AS different""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new long[] {
                    rs.getLong("lines"),
                    rs.getLong("movements"),
                    rs.getLong("missing"),
                    rs.getLong("extra"),
                    rs.getLong("different")
                })
                .single();
        List<String> accounts = jdbc.sql("""
                        WITH l AS (
                            SELECT account_id, count(*) AS n, coalesce(sum(amount) FILTER (WHERE side = 'debit'), 0) AS d,
                                   coalesce(sum(amount) FILTER (WHERE side = 'credit'), 0) AS c
                            FROM ledger.entry_lines WHERE organization_id = :organizationId GROUP BY account_id),
                        m AS (
                            SELECT account_id, count(*) AS n, coalesce(sum(amount) FILTER (WHERE side = 'debit'), 0) AS d,
                                   coalesce(sum(amount) FILTER (WHERE side = 'credit'), 0) AS c
                            FROM ledger.movements WHERE organization_id = :organizationId GROUP BY account_id)
                        SELECT coalesce(l.account_id, m.account_id)::text
                        FROM l FULL JOIN m ON m.account_id = l.account_id
                        WHERE (l.n, l.d, l.c) IS DISTINCT FROM (m.n, m.d, m.c)
                        ORDER BY 1""")
                .param("organizationId", organizationId)
                .query(String.class)
                .list();
        figures.put("lines", counts[0]);
        figures.put("movements", counts[1]);
        figures.put("missing", counts[2]);
        figures.put("extra", counts[3]);
        figures.put("different", counts[4]);
        figures.put("accountsDifferent", (long) accounts.size());
        if (counts[3] > 0 || counts[4] > 0) {
            return Outcome.fails(figures, context.examples(accounts));
        }
        if (counts[2] == 0) {
            return Outcome.holds(figures);
        }
        long lag = 0;
        long retrying = 0;
        long failed = 0;
        Instant measuredAt = null;
        for (PartitionLag partition : lags.all()) {
            if (!MovementProjection.CONSUMER.equals(partition.consumer())) {
                continue;
            }
            if (EventCatalog.MOVEMENTS.name().equals(partition.topic())) {
                lag += partition.lag();
            } else if (partition.topic().endsWith(".failed")) {
                failed += partition.lag();
            } else {
                retrying += partition.lag();
            }
            if (measuredAt == null || partition.measuredAt().isBefore(measuredAt)) {
                measuredAt = partition.measuredAt();
            }
        }
        figures.put("consumerLag", lag);
        figures.put("consumerRetrying", retrying);
        figures.put("consumerFailed", failed);
        boolean fresh = measuredAt != null && !measuredAt.isBefore(context.now().minus(staleAfter));
        OutboxStore.Flow flow = outbox.flow(
                organizationId, EventCatalog.MOVEMENTS.name(), measuredAt == null ? Instant.EPOCH : measuredAt);
        figures.put("outboxUnpublished", flow.unpublished());
        figures.put("publishedSinceMeasured", flow.publishedAfter());
        boolean onItsWay = !fresh || lag > 0 || retrying > 0 || flow.unpublished() > 0 || flow.publishedAfter() > 0;
        if (onItsWay) {
            return Outcome.notEvaluable(fresh ? "projection_behind" : "lag_not_measured", figures);
        }
        return Outcome.fails(figures, context.examples(accounts));
    }
}
