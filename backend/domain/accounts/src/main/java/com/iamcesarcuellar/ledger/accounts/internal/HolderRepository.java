package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.DocumentType;
import com.iamcesarcuellar.ledger.accounts.HolderDocument;
import com.iamcesarcuellar.ledger.accounts.HolderKind;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class HolderRepository {

    private static final String SELECT = """
            SELECT id, kind, name, external_reference, document_type, document_number FROM accounts.holders
            """;

    private final JdbcClient jdbc;

    public HolderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<HolderView> findByReference(UUID organizationId, String externalReference) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND external_reference = :reference")
                .param("organizationId", organizationId)
                .param("reference", externalReference)
                .query((rs, row) -> read(rs, ""))
                .optional();
    }

    /** Locks the holder's row: a document is set once, and two requests to set it run one after the other. */
    public Optional<HolderView> lockForUpdate(UUID organizationId, UUID holderId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND id = :id FOR UPDATE")
                .param("organizationId", organizationId)
                .param("id", holderId)
                .query((rs, row) -> read(rs, ""))
                .optional();
    }

    /** The holder of the organization that has this document, if any. */
    public Optional<UUID> findIdByDocument(UUID organizationId, HolderDocument document) {
        return jdbc.sql("""
                        SELECT id FROM accounts.holders
                        WHERE organization_id = :organizationId AND document_type = :type AND document_number = :number""")
                .param("organizationId", organizationId)
                .param("type", document.type().code())
                .param("number", document.number())
                .query(UUID.class)
                .optional();
    }

    public void insert(UUID organizationId, HolderView holder, Instant now) {
        HolderDocument document = holder.document();
        jdbc.sql("""
                        INSERT INTO accounts.holders (id, organization_id, kind, name, external_reference, document_type,
                            document_number, created_at, updated_at)
                        VALUES (:id, :organizationId, :kind, :name, :reference, :documentType, :documentNumber, :now, :now)""")
                .param("id", holder.id())
                .param("organizationId", organizationId)
                .param("kind", holder.kind().code())
                .param("name", holder.name())
                .param("reference", holder.externalReference())
                .param("documentType", document == null ? null : document.type().code(), Types.VARCHAR)
                .param("documentNumber", document == null ? null : document.number(), Types.VARCHAR)
                .param("now", Sql.timestamp(now))
                .update();
    }

    /** Gives a holder that has none its document; the database refuses to change one already given. */
    public void setDocument(UUID holderId, HolderDocument document, Instant now) {
        jdbc.sql("""
                        UPDATE accounts.holders SET document_type = :type, document_number = :number, updated_at = :now
                        WHERE id = :id""")
                .param("id", holderId)
                .param("type", document.type().code())
                .param("number", document.number())
                .param("now", Sql.timestamp(now))
                .update();
    }

    /** A holder from columns named with {@code prefix}: id, kind, name, reference, document type and number. */
    static HolderView read(ResultSet rs, String prefix) throws SQLException {
        String type = rs.getString(prefix + "document_type");
        HolderDocument document = type == null
                ? null
                : new HolderDocument(DocumentType.fromCode(type), rs.getString(prefix + "document_number"));
        return new HolderView(
                rs.getObject(prefix + "id", UUID.class),
                HolderKind.fromCode(rs.getString(prefix + "kind")),
                rs.getString(prefix + "name"),
                rs.getString(prefix + "external_reference"),
                document);
    }
}
