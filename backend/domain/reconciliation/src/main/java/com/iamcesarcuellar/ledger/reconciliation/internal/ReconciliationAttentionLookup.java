package com.iamcesarcuellar.ledger.reconciliation.internal;

import com.iamcesarcuellar.ledger.reconciliation.ReconciliationAttention;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** What asks for attention in the reconciliation, read from its own schema. */
@Component
public class ReconciliationAttentionLookup implements ReconciliationAttention {

    private final JdbcClient jdbc;

    public ReconciliationAttentionLookup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Attention attention(UUID organizationId) {
        boolean enrolled =
                jdbc.sql("SELECT count(*) FROM reconciliation.participants WHERE organization_id = :organizationId")
                                .param("organizationId", organizationId)
                                .query(Long.class)
                                .single()
                        > 0;
        Object[] open = jdbc.sql("""
                        SELECT count(*) AS open, min(opened_at) AS oldest FROM reconciliation.differences
                        WHERE organization_id = :organizationId AND status = 'open'""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new Object[] {rs.getLong("open"), rs.getObject("oldest", OffsetDateTime.class)})
                .single();
        List<UUID> proposers = jdbc.sql("""
                        SELECT proposed_by FROM reconciliation.resolutions
                        WHERE organization_id = :organizationId AND status = 'pending' ORDER BY id""")
                .param("organizationId", organizationId)
                .query(UUID.class)
                .list();
        OffsetDateTime oldest = (OffsetDateTime) open[1];
        return new Attention(enrolled, (Long) open[0], oldest == null ? null : oldest.toInstant(), proposers);
    }
}
