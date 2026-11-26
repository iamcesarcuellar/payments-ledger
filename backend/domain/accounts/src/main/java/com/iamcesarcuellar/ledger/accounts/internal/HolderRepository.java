package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.HolderKind;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class HolderRepository {

    private final JdbcClient jdbc;

    public HolderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<HolderView> findByReference(UUID organizationId, String externalReference) {
        return jdbc.sql("""
                        SELECT id, kind, name, external_reference FROM accounts.holders
                        WHERE organization_id = :organizationId AND external_reference = :reference""")
                .param("organizationId", organizationId)
                .param("reference", externalReference)
                .query((rs, row) -> new HolderView(rs.getObject("id", UUID.class), HolderKind.fromCode(rs.getString("kind")),
                        rs.getString("name"), rs.getString("external_reference")))
                .optional();
    }

    public void insert(UUID organizationId, HolderView holder, Instant now) {
        jdbc.sql("""
                        INSERT INTO accounts.holders (id, organization_id, kind, name, external_reference, created_at, updated_at)
                        VALUES (:id, :organizationId, :kind, :name, :reference, :now, :now)""")
                .param("id", holder.id())
                .param("organizationId", organizationId)
                .param("kind", holder.kind().code())
                .param("name", holder.name())
                .param("reference", holder.externalReference())
                .param("now", Sql.timestamp(now))
                .update();
    }
}
