package com.iamcesarcuellar.ledger.accounts.internal;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** One chart per organization: the catalogue version it holds and the counter that numbers wallet accounts. */
@Repository
public class ChartRepository {

    private final JdbcClient jdbc;

    public ChartRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID organizationId, int catalogueVersion, Instant now) {
        jdbc.sql("""
                        INSERT INTO accounts.charts (organization_id, catalogue_version, created_at, updated_at)
                        VALUES (:organizationId, :version, :now, :now)""")
                .param("organizationId", organizationId)
                .param("version", catalogueVersion)
                .param("now", Sql.timestamp(now))
                .update();
    }

    /**
     * Takes the next wallet number of the organization. The row stays locked until the transaction
     * ends, so the wallets of one organization are created one after another.
     */
    public Optional<Long> nextWalletNumber(UUID organizationId, Instant now) {
        return jdbc.sql("""
                        UPDATE accounts.charts SET last_wallet_number = last_wallet_number + 1, updated_at = :now
                        WHERE organization_id = :organizationId
                        RETURNING last_wallet_number""")
                .param("organizationId", organizationId)
                .param("now", Sql.timestamp(now))
                .query(Long.class)
                .optional();
    }

    /** Locks up to {@code limit} charts older than {@code version}, skipping those another instance holds. */
    public List<UUID> lockOutdated(int version, int limit) {
        return jdbc.sql("""
                        SELECT organization_id FROM accounts.charts WHERE catalogue_version < :version
                        ORDER BY organization_id LIMIT :limit FOR UPDATE SKIP LOCKED""")
                .param("version", version)
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    public void markUpgraded(UUID organizationId, int version, Instant now) {
        jdbc.sql(
                        "UPDATE accounts.charts SET catalogue_version = :version, updated_at = :now WHERE organization_id = :organizationId")
                .param("organizationId", organizationId)
                .param("version", version)
                .param("now", Sql.timestamp(now))
                .update();
    }
}
