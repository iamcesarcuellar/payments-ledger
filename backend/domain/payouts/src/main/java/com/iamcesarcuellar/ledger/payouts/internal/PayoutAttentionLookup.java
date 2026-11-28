package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.payouts.PayoutAttention;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The payouts late in transit, by the product's cutoffs, read from the payouts' own schema. */
@Component
public class PayoutAttentionLookup implements PayoutAttention {

    private final JdbcClient jdbc;
    private final CronExpression cutoff;
    private final ZoneId zone;

    public PayoutAttentionLookup(JdbcClient jdbc, PayoutsProperties properties) {
        this.jdbc = jdbc;
        this.cutoff = CronExpression.parse(properties.cutoff());
        this.zone = ZoneId.of(properties.cutoffZone());
    }

    @Override
    @Transactional(readOnly = true)
    public Late late(UUID organizationId, Instant now) {
        Instant before = cutoffBeforeLast(now);
        if (before == null) {
            return new Late(0, null, null);
        }
        return jdbc.sql("""
                        SELECT count(*) AS payouts, min(requested_at) AS oldest FROM payouts.payouts
                        WHERE organization_id = :organizationId AND status IN ('requested', 'batched', 'sent')
                            AND requested_at < :before""")
                .param("organizationId", organizationId)
                .param("before", OffsetDateTime.ofInstant(before, ZoneOffset.UTC))
                .query((rs, row) -> {
                    OffsetDateTime oldest = rs.getObject("oldest", OffsetDateTime.class);
                    return new Late(rs.getLong("payouts"), oldest == null ? null : oldest.toInstant(), before);
                })
                .single();
    }

    /** The cutoff before the last one that has come by {@code now}, looking back two weeks at most. */
    private Instant cutoffBeforeLast(Instant now) {
        ZonedDateTime cursor = now.atZone(zone).minusDays(14);
        ZonedDateTime previous = null;
        ZonedDateTime last = null;
        while (true) {
            ZonedDateTime next = cutoff.next(cursor);
            if (next == null || next.toInstant().isAfter(now)) {
                break;
            }
            previous = last;
            last = next;
            cursor = next;
        }
        return previous == null ? null : previous.toInstant();
    }
}
