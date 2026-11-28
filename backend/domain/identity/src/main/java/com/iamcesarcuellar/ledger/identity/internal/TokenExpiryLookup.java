package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.identity.TokenExpiries;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The tokens that expire soon, read from identity's own schema. */
@Component
public class TokenExpiryLookup implements TokenExpiries {

    private final JdbcClient jdbc;

    public TokenExpiryLookup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Expiring expiring(UUID organizationId, Instant now, Instant until) {
        return jdbc.sql("""
                        SELECT count(*) AS tokens, min(expires_at) AS soonest FROM identity.api_tokens
                        WHERE organization_id = :organizationId AND revoked_at IS NULL
                            AND expires_at > :now AND expires_at <= :until""")
                .param("organizationId", organizationId)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .param("until", OffsetDateTime.ofInstant(until, ZoneOffset.UTC))
                .query((rs, row) -> {
                    OffsetDateTime soonest = rs.getObject("soonest", OffsetDateTime.class);
                    return new Expiring(rs.getLong("tokens"), soonest == null ? null : soonest.toInstant());
                })
                .single();
    }
}
