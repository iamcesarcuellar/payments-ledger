package com.iamcesarcuellar.ledger.webhooks.internal;

import com.iamcesarcuellar.ledger.webhooks.WebhookAttention;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** What asks for attention in the webhooks, read from their own schema. */
@Component
public class WebhookAttentionLookup implements WebhookAttention {

    private final JdbcClient jdbc;

    public WebhookAttentionLookup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Attention attention(UUID organizationId) {
        return jdbc.sql("""
                        SELECT (SELECT count(*) FROM webhooks.endpoints
                                WHERE organization_id = :organizationId AND status = 'disabled') AS disabled,
                               (SELECT count(*) FROM webhooks.deliveries
                                WHERE organization_id = :organizationId AND status = 'failed') AS failed""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new Attention(rs.getLong("disabled"), rs.getLong("failed")))
                .single();
    }
}
