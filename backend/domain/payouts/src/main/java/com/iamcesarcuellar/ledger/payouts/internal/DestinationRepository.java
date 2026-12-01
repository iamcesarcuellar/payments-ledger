package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.accounts.DocumentType;
import com.iamcesarcuellar.ledger.payouts.BankAccountType;
import com.iamcesarcuellar.ledger.payouts.DestinationStatus;
import java.sql.Types;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The bank accounts wallets are paid out to, in explicit SQL. They never change but for their deactivation. */
@Repository
public class DestinationRepository {

    private static final String SELECT = """
            SELECT id, organization_id, wallet_id, bank_code, bank_name, account_type, account_number, holder_name,
                   holder_document_type, holder_document_number, status, created_at, created_by, deactivated_at,
                   deactivated_by
            FROM payouts.destinations
            """;

    private static final RowMapper<Destination> MAPPER = (rs, row) -> new Destination(
            rs.getObject("id", UUID.class),
            rs.getObject("organization_id", UUID.class),
            rs.getObject("wallet_id", UUID.class),
            rs.getString("bank_code"),
            rs.getString("bank_name"),
            BankAccountType.fromCode(rs.getString("account_type")),
            rs.getString("account_number"),
            rs.getString("holder_name"),
            DocumentType.fromCode(rs.getString("holder_document_type")),
            rs.getString("holder_document_number"),
            DestinationStatus.fromCode(rs.getString("status")),
            PayoutsSql.instant(rs, "created_at"),
            rs.getObject("created_by", UUID.class),
            PayoutsSql.instant(rs, "deactivated_at"),
            rs.getObject("deactivated_by", UUID.class));

    private final JdbcClient jdbc;

    public DestinationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Destination> find(UUID organizationId, UUID walletId, UUID destinationId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND wallet_id = :walletId AND id = :id")
                .param("organizationId", organizationId)
                .param("walletId", walletId)
                .param("id", destinationId)
                .query(MAPPER)
                .optional();
    }

    public Optional<Destination> lock(UUID organizationId, UUID walletId, UUID destinationId) {
        return jdbc.sql(SELECT
                        + "WHERE organization_id = :organizationId AND wallet_id = :walletId AND id = :id FOR UPDATE")
                .param("organizationId", organizationId)
                .param("walletId", walletId)
                .param("id", destinationId)
                .query(MAPPER)
                .optional();
    }

    /** The wallet's destinations, newest first. */
    public List<Destination> ofWallet(UUID organizationId, UUID walletId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND wallet_id = :walletId ORDER BY id DESC")
                .param("organizationId", organizationId)
                .param("walletId", walletId)
                .query(MAPPER)
                .list();
    }

    /** The organization's destinations with these identifiers. */
    public Map<UUID, Destination> find(UUID organizationId, Collection<UUID> ids) {
        Map<UUID, Destination> found = new HashMap<>();
        if (ids.isEmpty()) {
            return found;
        }
        for (Destination destination : jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND id IN (:ids)")
                .param("organizationId", organizationId)
                .param("ids", List.copyOf(ids))
                .query(MAPPER)
                .list()) {
            found.put(destination.id(), destination);
        }
        return found;
    }

    /** The wallet's active destination for that bank account, if any. */
    public Optional<Destination> activeFor(UUID walletId, String bankCode, String accountNumber) {
        return jdbc.sql(SELECT
                        + "WHERE wallet_id = :walletId AND bank_code = :bankCode AND account_number = :accountNumber "
                        + "AND status = 'active'")
                .param("walletId", walletId)
                .param("bankCode", bankCode)
                .param("accountNumber", accountNumber)
                .query(MAPPER)
                .optional();
    }

    /** Inserts the destination; false when the wallet has that bank account active already (a request at the same time). */
    public boolean insert(Destination destination) {
        return jdbc.sql("""
                        INSERT INTO payouts.destinations (id, organization_id, wallet_id, bank_code, bank_name, account_type,
                            account_number, holder_name, holder_document_type, holder_document_number, status, created_at,
                            created_by)
                        VALUES (:id, :organizationId, :walletId, :bankCode, :bankName, :accountType, :accountNumber, :holderName,
                            :documentType, :documentNumber, 'active', :createdAt, :createdBy)
                        ON CONFLICT (wallet_id, bank_code, account_number) WHERE status = 'active' DO NOTHING""")
                        .param("id", destination.id())
                        .param("organizationId", destination.organizationId())
                        .param("walletId", destination.walletId())
                        .param("bankCode", destination.bankCode())
                        .param("bankName", destination.bankName(), Types.VARCHAR)
                        .param("accountType", destination.accountType().code())
                        .param("accountNumber", destination.accountNumber())
                        .param("holderName", destination.holderName())
                        .param("documentType", destination.documentType().code())
                        .param("documentNumber", destination.documentNumber())
                        .param("createdAt", PayoutsSql.timestamp(destination.createdAt()))
                        .param("createdBy", destination.createdBy())
                        .update()
                == 1;
    }

    public void deactivate(UUID destinationId, UUID by, Instant now) {
        jdbc.sql("""
                        UPDATE payouts.destinations SET status = 'inactive', deactivated_at = :now, deactivated_by = :by
                        WHERE id = :id AND status = 'active'""")
                .param("id", destinationId)
                .param("now", PayoutsSql.timestamp(now))
                .param("by", by)
                .update();
    }
}
