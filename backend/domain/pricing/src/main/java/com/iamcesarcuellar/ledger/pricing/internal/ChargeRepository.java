package com.iamcesarcuellar.ledger.pricing.internal;

import com.iamcesarcuellar.ledger.accounts.HolderKind;
import com.iamcesarcuellar.ledger.pricing.Charge;
import com.iamcesarcuellar.ledger.pricing.ChargeConcept;
import com.iamcesarcuellar.ledger.pricing.ChargeSet;
import com.iamcesarcuellar.ledger.pricing.Rail;
import com.iamcesarcuellar.ledger.pricing.WithholdingTax;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * What payments were charged, in explicit SQL. A payment's charges are inserted once and never change; only their
 * undoing is written later, once (ADR 50). Every query is scoped to one organization.
 */
@Repository
public class ChargeRepository {

    private static final String HEADER = """
            SELECT payment_id, organization_id, wallet_id, holder_kind, rail, currency, amount, net_amount, charge_count,
                   release_delay_seconds, release_delay_id, credited_at, undone_at, undone_by
            FROM pricing.payment_charges
            """;

    private static final String LINES = """
            SELECT l.payment_id, l.line_no, l.concept, l.base, l.rate, l.calculated_amount, l.amount, l.fee_tariff_id,
                   l.vat_rate_id, l.withholding_version_id, l.withholding_rule_id, v.name AS rule_name, r.tax AS rule_tax,
                   f.fixed_amount, f.minimum_amount, f.maximum_amount
            FROM pricing.payment_charge_lines l
            LEFT JOIN pricing.withholding_rule_versions v ON v.id = l.withholding_version_id
            LEFT JOIN pricing.withholding_rules r ON r.id = l.withholding_rule_id
            LEFT JOIN pricing.fee_tariffs f ON f.id = l.fee_tariff_id
            WHERE l.payment_id IN (:ids)
            ORDER BY l.payment_id, l.line_no""";

    /** A row of the withholding summary: one rule at one rate, over a merchant's payments of a year. */
    public record SummaryLine(
            UUID ruleId, WithholdingTax tax, String concept, int rate, long payments, long base, long withheld) {}

    /** The payments of a merchant's year that had a withholding, counted, and their amounts added up. */
    record SummaryTotals(long payments, long base) {}

    private final JdbcClient jdbc;
    private final NamedParameterJdbcTemplate batches;

    public ChargeRepository(JdbcClient jdbc, NamedParameterJdbcTemplate batches) {
        this.jdbc = jdbc;
        this.batches = batches;
    }

    /** Writes the payment's charges: its header, then each charge numbered from 1. */
    void insert(ChargeSet set) {
        jdbc.sql("""
                        INSERT INTO pricing.payment_charges (payment_id, organization_id, wallet_id, holder_kind, rail,
                            currency, amount, net_amount, charge_count, release_delay_seconds, release_delay_id, credited_at)
                        VALUES (:paymentId, :organizationId, :walletId, :holderKind, :rail, :currency, :amount, :net,
                            :count, :delay, :delayId, :creditedAt)""")
                .param("paymentId", set.paymentId())
                .param("organizationId", set.organizationId())
                .param("walletId", set.walletId())
                .param("holderKind", set.holderKind().code())
                .param("rail", set.rail().code())
                .param("currency", set.currency())
                .param("amount", set.amount())
                .param("net", set.net())
                .param("count", set.charges().size())
                .param("delay", Math.toIntExact(set.releaseDelay().toSeconds()))
                .param("delayId", set.releaseVersionId(), Types.OTHER)
                .param("creditedAt", PricingSql.timestamp(set.creditedAt()))
                .update();
        if (set.charges().isEmpty()) {
            return;
        }
        batches.batchUpdate(
                """
                        INSERT INTO pricing.payment_charge_lines (payment_id, line_no, organization_id, charge_count, concept,
                            base, rate, calculated_amount, amount, fee_tariff_id, vat_rate_id, withholding_version_id,
                            withholding_rule_id)
                        VALUES (:paymentId, :number, :organizationId, :count, :concept, :base, :rate, :calculated, :amount,
                            :feeId, :vatId, :withholdingId, :ruleId)""",
                set.charges().stream()
                        .map(charge -> new MapSqlParameterSource()
                                .addValue("paymentId", set.paymentId())
                                .addValue("number", charge.number())
                                .addValue("organizationId", set.organizationId())
                                .addValue("count", set.charges().size())
                                .addValue("concept", charge.concept().code())
                                .addValue("base", charge.base())
                                .addValue("rate", charge.rate())
                                .addValue("calculated", charge.calculatedAmount())
                                .addValue("amount", charge.amount())
                                .addValue(
                                        "feeId",
                                        charge.concept() == ChargeConcept.FEE ? charge.versionId() : null,
                                        Types.OTHER)
                                .addValue(
                                        "vatId",
                                        charge.concept() == ChargeConcept.VAT ? charge.versionId() : null,
                                        Types.OTHER)
                                .addValue(
                                        "withholdingId",
                                        charge.concept() == ChargeConcept.WITHHOLDING ? charge.versionId() : null,
                                        Types.OTHER)
                                .addValue("ruleId", charge.ruleId(), Types.OTHER))
                        .toArray(MapSqlParameterSource[]::new));
    }

    Optional<ChargeSet> find(UUID organizationId, UUID paymentId) {
        return Optional.ofNullable(find(organizationId, List.of(paymentId), "").get(paymentId));
    }

    Map<UUID, ChargeSet> findAll(UUID organizationId, Collection<UUID> paymentIds) {
        return find(organizationId, paymentIds, "");
    }

    /** Locks the payment's charges until the transaction ends: the first step of undoing them. */
    Optional<ChargeSet> lock(UUID organizationId, UUID paymentId) {
        return Optional.ofNullable(
                find(organizationId, List.of(paymentId), " FOR UPDATE").get(paymentId));
    }

    /** Marks locked charges undone, once; the database refuses undoing them again. */
    void markUndone(UUID paymentId, Instant at, UUID undoneBy) {
        int changed = jdbc.sql("""
                        UPDATE pricing.payment_charges SET undone_at = :at, undone_by = :by
                        WHERE payment_id = :paymentId AND undone_at IS NULL""")
                .param("paymentId", paymentId)
                .param("at", PricingSql.timestamp(at))
                .param("by", undoneBy)
                .update();
        if (changed != 1) {
            throw new IllegalStateException("The charges of payment " + paymentId + " were not open under their lock");
        }
    }

    private Map<UUID, ChargeSet> find(UUID organizationId, Collection<UUID> paymentIds, String lock) {
        Map<UUID, ChargeSet> found = new LinkedHashMap<>();
        if (paymentIds.isEmpty()) {
            return found;
        }
        List<ChargeSet> headers = jdbc.sql(HEADER + "WHERE organization_id = :organizationId AND payment_id IN (:ids)"
                        + " ORDER BY payment_id" + lock)
                .param("organizationId", organizationId)
                .param("ids", List.copyOf(paymentIds))
                .query((rs, row) -> header(rs))
                .list();
        if (headers.isEmpty()) {
            return found;
        }
        Map<UUID, List<Charge>> lines = new HashMap<>();
        jdbc.sql(LINES)
                .param("ids", headers.stream().map(ChargeSet::paymentId).toList())
                .query((RowCallbackHandler)
                        rs -> lines.computeIfAbsent(rs.getObject("payment_id", UUID.class), id -> new ArrayList<>())
                                .add(charge(rs)));
        for (ChargeSet header : headers) {
            found.put(
                    header.paymentId(),
                    new ChargeSet(
                            header.paymentId(),
                            header.organizationId(),
                            header.walletId(),
                            header.holderKind(),
                            header.rail(),
                            header.amount(),
                            header.currency(),
                            header.net(),
                            header.creditedAt(),
                            header.releaseDelay(),
                            header.releaseVersionId(),
                            lines.getOrDefault(header.paymentId(), List.of()),
                            header.undoneAt(),
                            header.undoneBy()));
        }
        return found;
    }

    /**
     * The withholdings of a merchant's payments credited in {@code [from, to)} and not undone, one row per rule and
     * rate: how many payments, the amounts they were applied to and what was withheld.
     */
    List<SummaryLine> summaryLines(UUID organizationId, UUID walletId, Instant from, Instant to) {
        return jdbc.sql("""
                        SELECT l.withholding_rule_id, r.tax, v.name, l.rate, count(DISTINCT l.payment_id) AS payments,
                               sum(l.base) AS base, sum(l.amount) AS withheld
                        FROM pricing.payment_charges c
                        JOIN pricing.payment_charge_lines l ON l.payment_id = c.payment_id AND l.concept = 'withholding'
                        JOIN pricing.withholding_rule_versions v ON v.id = l.withholding_version_id
                        JOIN pricing.withholding_rules r ON r.id = l.withholding_rule_id
                        WHERE c.organization_id = :organizationId AND c.wallet_id = :walletId AND c.undone_at IS NULL
                            AND c.credited_at >= :from AND c.credited_at < :to
                        GROUP BY l.withholding_rule_id, r.tax, v.name, l.rate
                        ORDER BY l.withholding_rule_id, l.rate, v.name""")
                .param("organizationId", organizationId)
                .param("walletId", walletId)
                .param("from", PricingSql.timestamp(from))
                .param("to", PricingSql.timestamp(to))
                .query((rs, row) -> new SummaryLine(
                        rs.getObject("withholding_rule_id", UUID.class),
                        WithholdingTax.fromCode(rs.getString("tax")),
                        rs.getString("name"),
                        rs.getInt("rate"),
                        rs.getLong("payments"),
                        rs.getLong("base"),
                        rs.getLong("withheld")))
                .list();
    }

    /** The merchant's payments of {@code [from, to)}, not undone, that had at least one withholding, and their amounts. */
    SummaryTotals summaryTotals(UUID organizationId, UUID walletId, Instant from, Instant to) {
        return jdbc.sql("""
                        SELECT count(*) AS payments, coalesce(sum(c.amount), 0) AS base
                        FROM pricing.payment_charges c
                        WHERE c.organization_id = :organizationId AND c.wallet_id = :walletId AND c.undone_at IS NULL
                            AND c.credited_at >= :from AND c.credited_at < :to
                            AND EXISTS (SELECT 1 FROM pricing.payment_charge_lines l
                                        WHERE l.payment_id = c.payment_id AND l.concept = 'withholding')""")
                .param("organizationId", organizationId)
                .param("walletId", walletId)
                .param("from", PricingSql.timestamp(from))
                .param("to", PricingSql.timestamp(to))
                .query((rs, row) -> new SummaryTotals(rs.getLong("payments"), rs.getLong("base")))
                .single();
    }

    private static ChargeSet header(ResultSet rs) throws SQLException {
        return new ChargeSet(
                rs.getObject("payment_id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                rs.getObject("wallet_id", UUID.class),
                HolderKind.fromCode(rs.getString("holder_kind")),
                Rail.fromCode(rs.getString("rail")),
                rs.getLong("amount"),
                rs.getString("currency"),
                rs.getLong("net_amount"),
                PricingSql.instant(rs, "credited_at"),
                Duration.ofSeconds(rs.getInt("release_delay_seconds")),
                rs.getObject("release_delay_id", UUID.class),
                List.of(),
                PricingSql.instant(rs, "undone_at"),
                rs.getObject("undone_by", UUID.class));
    }

    private static Charge charge(ResultSet rs) throws SQLException {
        ChargeConcept concept = ChargeConcept.fromCode(rs.getString("concept"));
        String tax = rs.getString("rule_tax");
        UUID versionId = switch (concept) {
            case FEE -> rs.getObject("fee_tariff_id", UUID.class);
            case VAT -> rs.getObject("vat_rate_id", UUID.class);
            case WITHHOLDING -> rs.getObject("withholding_version_id", UUID.class);
        };
        boolean fee = concept == ChargeConcept.FEE;
        return new Charge(
                rs.getInt("line_no"),
                concept,
                tax == null ? null : WithholdingTax.fromCode(tax),
                rs.getString("rule_name"),
                rs.getLong("base"),
                rs.getInt("rate"),
                fee ? PricingSql.longValue(rs, "fixed_amount") : null,
                fee ? PricingSql.longValue(rs, "minimum_amount") : null,
                fee ? PricingSql.longValue(rs, "maximum_amount") : null,
                rs.getLong("calculated_amount"),
                rs.getLong("amount"),
                versionId,
                rs.getObject("withholding_rule_id", UUID.class));
    }
}
