package com.iamcesarcuellar.ledger.reconciliation.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Proposed adjustments and their decisions, in explicit SQL (ADR 94, 95). */
@Repository
public class ResolutionRepository {

    public static final String PENDING = "pending";
    public static final String APPROVED = "approved";
    public static final String REJECTED = "rejected";
    public static final String WITHDRAWN = "withdrawn";
    public static final String CANCELLED = "cancelled";

    /**
     * A proposed adjusting entry of a difference: its two accounts and amount, its effect on the clearing account (the
     * difference's amount), who proposed it and why, and its decision.
     */
    public record Resolution(
            UUID id,
            UUID organizationId,
            UUID differenceId,
            String status,
            long effect,
            long amount,
            UUID debitAccount,
            UUID creditAccount,
            UUID proposedBy,
            Instant proposedAt,
            String proposalNote,
            UUID decidedBy,
            Instant decidedAt,
            String decisionNote,
            String cancelReason,
            UUID entryId,
            Instant entryRecordedAt) {

        public boolean isPending() {
            return PENDING.equals(status);
        }
    }

    private static final String SELECT = """
            SELECT id, organization_id, difference_id, status, effect, amount, debit_account, credit_account, proposed_by,
                   proposed_at, proposal_note, decided_by, decided_at, decision_note, cancel_reason, entry_id, entry_recorded_at
            FROM reconciliation.resolutions
            """;

    private static final RowMapper<Resolution> MAPPER = (rs, row) -> resolution(rs);

    private final JdbcClient jdbc;

    public ResolutionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Resolution> find(UUID organizationId, UUID id) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND id = :id")
                .param("organizationId", organizationId)
                .param("id", id)
                .query(MAPPER)
                .optional();
    }

    Optional<Resolution> lock(UUID organizationId, UUID id) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND id = :id FOR UPDATE")
                .param("organizationId", organizationId)
                .param("id", id)
                .query(MAPPER)
                .optional();
    }

    Optional<Resolution> pendingOf(UUID differenceId) {
        return jdbc.sql(SELECT + "WHERE difference_id = :differenceId AND status = 'pending' FOR UPDATE")
                .param("differenceId", differenceId)
                .query(MAPPER)
                .optional();
    }

    Optional<Resolution> approvedOf(UUID differenceId) {
        return jdbc.sql(SELECT + "WHERE difference_id = :differenceId AND status = 'approved'")
                .param("differenceId", differenceId)
                .query(MAPPER)
                .optional();
    }

    /** The difference's resolutions, oldest first. */
    public List<Resolution> of(UUID differenceId) {
        return jdbc.sql(SELECT + "WHERE difference_id = :differenceId ORDER BY id")
                .param("differenceId", differenceId)
                .query(MAPPER)
                .list();
    }

    /** What the organization's approved adjustments add to the clearing account, of entries recorded at or after the instant. */
    long adjustedFrom(UUID organizationId, Instant from) {
        return jdbc.sql("""
                        SELECT coalesce(sum(effect), 0) FROM reconciliation.resolutions
                        WHERE organization_id = :organizationId AND status = 'approved' AND entry_recorded_at >= :from""")
                .param("organizationId", organizationId)
                .param("from", ReconciliationSql.timestamp(from))
                .query(Long.class)
                .single();
    }

    void insert(Resolution resolution) {
        jdbc.sql("""
                        INSERT INTO reconciliation.resolutions (id, organization_id, difference_id, status, effect, amount,
                            debit_account, credit_account, proposed_by, proposed_at, proposal_note)
                        VALUES (:id, :organizationId, :differenceId, 'pending', :effect, :amount, :debit, :credit, :proposedBy,
                            :proposedAt, :note)""")
                .param("id", resolution.id())
                .param("organizationId", resolution.organizationId())
                .param("differenceId", resolution.differenceId())
                .param("effect", resolution.effect())
                .param("amount", resolution.amount())
                .param("debit", resolution.debitAccount())
                .param("credit", resolution.creditAccount())
                .param("proposedBy", resolution.proposedBy())
                .param("proposedAt", ReconciliationSql.timestamp(resolution.proposedAt()))
                .param("note", resolution.proposalNote())
                .update();
    }

    void approved(UUID id, UUID decidedBy, String note, UUID entryId, Instant entryRecordedAt, Instant now) {
        jdbc.sql("""
                        UPDATE reconciliation.resolutions SET status = 'approved', decided_by = :decidedBy, decided_at = :now,
                            decision_note = :note, entry_id = :entryId, entry_recorded_at = :recordedAt
                        WHERE id = :id AND status = 'pending'""")
                .param("id", id)
                .param("decidedBy", decidedBy)
                .param("note", note, Types.VARCHAR)
                .param("entryId", entryId)
                .param("recordedAt", ReconciliationSql.timestamp(entryRecordedAt))
                .param("now", ReconciliationSql.timestamp(now))
                .update();
    }

    /** Rejected or withdrawn by a person, or cancelled by the system with a reason, with an optional note. */
    void decided(UUID id, String status, UUID decidedBy, String note, String cancelReason, Instant now) {
        jdbc.sql("""
                        UPDATE reconciliation.resolutions SET status = :status, decided_by = :decidedBy, decided_at = :now,
                            decision_note = :note, cancel_reason = :reason
                        WHERE id = :id AND status = 'pending'""")
                .param("id", id)
                .param("status", status)
                .param("decidedBy", decidedBy)
                .param("note", note, Types.VARCHAR)
                .param("reason", cancelReason, Types.VARCHAR)
                .param("now", ReconciliationSql.timestamp(now))
                .update();
    }

    private static Resolution resolution(ResultSet rs) throws SQLException {
        return new Resolution(
                rs.getObject("id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                rs.getObject("difference_id", UUID.class),
                rs.getString("status"),
                rs.getLong("effect"),
                rs.getLong("amount"),
                rs.getObject("debit_account", UUID.class),
                rs.getObject("credit_account", UUID.class),
                rs.getObject("proposed_by", UUID.class),
                ReconciliationSql.instant(rs, "proposed_at"),
                rs.getString("proposal_note"),
                rs.getObject("decided_by", UUID.class),
                ReconciliationSql.instant(rs, "decided_at"),
                rs.getString("decision_note"),
                rs.getString("cancel_reason"),
                rs.getObject("entry_id", UUID.class),
                ReconciliationSql.instant(rs, "entry_recorded_at"));
    }
}
