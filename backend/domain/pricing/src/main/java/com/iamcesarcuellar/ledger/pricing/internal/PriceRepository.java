package com.iamcesarcuellar.ledger.pricing.internal;

import com.iamcesarcuellar.ledger.pricing.Rail;
import com.iamcesarcuellar.ledger.pricing.WithholdingTax;
import java.sql.Types;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The versions of an organization's prices, in explicit SQL. Versions are only ever inserted (the database refuses
 * every update and delete); the version in force at an instant is the latest one of its series not after it. Every
 * query is scoped to one organization.
 *
 * <p>The organization's price lock orders price changes against the payments priced with them (ADR 49): a
 * transaction-level advisory lock keyed by the organization, taken in shared mode by each payment of a merchant
 * before it reads any price and exclusively by each change before it reads or writes one. PostgreSQL queues the
 * requests of a heavyweight lock in order, so a change waits for the payments being priced, the payments that arrive
 * meanwhile wait for the change, and neither starves the other.
 */
@Repository
public class PriceRepository {

    /** The first key of the price lock: the same for every organization ("pric" in ASCII). */
    private static final int PRICE_LOCK = 0x70726963;

    private static final String FEE_COLUMNS = """
            id, organization_id, rail, wallet_id, enabled, rate, fixed_amount, minimum_amount, maximum_amount, created_by,
            effective_from""";
    private static final String RELEASE_COLUMNS =
            "id, organization_id, wallet_id, enabled, delay_seconds, created_by, effective_from";
    private static final String VERSION_COLUMNS =
            "id, organization_id, rule_id, name, rate, enabled, created_by, effective_from";
    private static final String AGENT_COLUMNS =
            "id, organization_id, legal_name, nit, address, city, created_by, effective_from";

    private static final RowMapper<FeeTariff> FEE = (rs, row) -> new FeeTariff(
            rs.getObject("id", UUID.class),
            rs.getObject("organization_id", UUID.class),
            Rail.fromCode(rs.getString("rail")),
            rs.getObject("wallet_id", UUID.class),
            rs.getBoolean("enabled"),
            PricingSql.integer(rs, "rate"),
            PricingSql.longValue(rs, "fixed_amount"),
            PricingSql.longValue(rs, "minimum_amount"),
            PricingSql.longValue(rs, "maximum_amount"),
            rs.getObject("created_by", UUID.class),
            PricingSql.instant(rs, "effective_from"));
    private static final RowMapper<VatRate> VAT = (rs, row) -> new VatRate(
            rs.getObject("id", UUID.class),
            rs.getObject("organization_id", UUID.class),
            rs.getInt("rate"),
            rs.getObject("created_by", UUID.class),
            PricingSql.instant(rs, "effective_from"));
    private static final RowMapper<ReleaseDelay> RELEASE = (rs, row) -> new ReleaseDelay(
            rs.getObject("id", UUID.class),
            rs.getObject("organization_id", UUID.class),
            rs.getObject("wallet_id", UUID.class),
            rs.getBoolean("enabled"),
            PricingSql.integer(rs, "delay_seconds"),
            rs.getObject("created_by", UUID.class),
            PricingSql.instant(rs, "effective_from"));
    private static final RowMapper<WithholdingRule> RULE = (rs, row) -> new WithholdingRule(
            rs.getObject("id", UUID.class),
            rs.getObject("organization_id", UUID.class),
            WithholdingTax.fromCode(rs.getString("tax")),
            rs.getObject("created_by", UUID.class),
            PricingSql.instant(rs, "created_at"));
    private static final RowMapper<WithholdingVersion> VERSION = (rs, row) -> new WithholdingVersion(
            rs.getObject("id", UUID.class),
            rs.getObject("organization_id", UUID.class),
            rs.getObject("rule_id", UUID.class),
            rs.getString("name"),
            rs.getInt("rate"),
            rs.getBoolean("enabled"),
            rs.getObject("created_by", UUID.class),
            PricingSql.instant(rs, "effective_from"));
    private static final RowMapper<WithholdingAgent> AGENT = (rs, row) -> new WithholdingAgent(
            rs.getObject("id", UUID.class),
            rs.getObject("organization_id", UUID.class),
            rs.getString("legal_name"),
            rs.getString("nit"),
            rs.getString("address"),
            rs.getString("city"),
            rs.getObject("created_by", UUID.class),
            PricingSql.instant(rs, "effective_from"));

    private final JdbcClient jdbc;

    public PriceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Takes the organization's price lock in shared mode until the transaction ends: a payment being priced. */
    void lockShared(UUID organizationId) {
        jdbc.sql("SELECT 1 FROM pg_advisory_xact_lock_shared(:lock, :organization)")
                .param("lock", PRICE_LOCK)
                .param("organization", lockKey(organizationId))
                .query(Integer.class)
                .single();
    }

    /** Takes the organization's price lock exclusively until the transaction ends: a price changing. */
    void lockExclusive(UUID organizationId) {
        jdbc.sql("SELECT 1 FROM pg_advisory_xact_lock(:lock, :organization)")
                .param("lock", PRICE_LOCK)
                .param("organization", lockKey(organizationId))
                .query(Integer.class)
                .single();
    }

    /**
     * The second key of the lock: the low 32 bits of the identifier, which are random in a UUID version 7. Two
     * organizations that shared a key would only wait for each other's changes, never price wrongly.
     */
    private static int lockKey(UUID organizationId) {
        return (int) organizationId.getLeastSignificantBits();
    }

    // Fees ------------------------------------------------------------------------------------------------------

    /** The version of a fee series in force at {@code at}: the default ({@code walletId} empty) or an exception. */
    Optional<FeeTariff> feeAt(UUID organizationId, Rail rail, UUID walletId, Instant at) {
        return jdbc.sql("SELECT " + FEE_COLUMNS + """
                         FROM pricing.fee_tariffs
                        WHERE organization_id = :organizationId AND rail = :rail
                            AND coalesce(wallet_id, '00000000-0000-0000-0000-000000000000'::uuid) = :series
                            AND effective_from <= :at
                        ORDER BY effective_from DESC LIMIT 1""")
                .param("organizationId", organizationId)
                .param("rail", rail.code())
                .param("series", PricingSql.series(walletId))
                .param("at", PricingSql.timestamp(at))
                .query(FEE)
                .optional();
    }

    /** Every version of a fee series, newest first. */
    List<FeeTariff> fees(UUID organizationId, Rail rail, UUID walletId) {
        return jdbc.sql("SELECT " + FEE_COLUMNS + """
                         FROM pricing.fee_tariffs
                        WHERE organization_id = :organizationId AND rail = :rail
                            AND coalesce(wallet_id, '00000000-0000-0000-0000-000000000000'::uuid) = :series
                        ORDER BY effective_from DESC""")
                .param("organizationId", organizationId)
                .param("rail", rail.code())
                .param("series", PricingSql.series(walletId))
                .query(FEE)
                .list();
    }

    void insertFee(FeeTariff fee) {
        jdbc.sql("""
                        INSERT INTO pricing.fee_tariffs (id, organization_id, rail, wallet_id, enabled, rate, fixed_amount,
                            minimum_amount, maximum_amount, created_by, effective_from)
                        VALUES (:id, :organizationId, :rail, :walletId, :enabled, :rate, :fixed, :minimum, :maximum,
                            :createdBy, :effectiveFrom)""")
                .param("id", fee.id())
                .param("organizationId", fee.organizationId())
                .param("rail", fee.rail().code())
                .param("walletId", fee.walletId(), Types.OTHER)
                .param("enabled", fee.enabled())
                .param("rate", fee.rate(), Types.INTEGER)
                .param("fixed", fee.fixedAmount(), Types.BIGINT)
                .param("minimum", fee.minimumAmount(), Types.BIGINT)
                .param("maximum", fee.maximumAmount(), Types.BIGINT)
                .param("createdBy", fee.createdBy())
                .param("effectiveFrom", PricingSql.timestamp(fee.effectiveFrom()))
                .update();
    }

    // VAT -------------------------------------------------------------------------------------------------------

    Optional<VatRate> vatAt(UUID organizationId, Instant at) {
        return jdbc.sql("""
                        SELECT id, organization_id, rate, created_by, effective_from FROM pricing.vat_rates
                        WHERE organization_id = :organizationId AND effective_from <= :at
                        ORDER BY effective_from DESC LIMIT 1""")
                .param("organizationId", organizationId)
                .param("at", PricingSql.timestamp(at))
                .query(VAT)
                .optional();
    }

    List<VatRate> vats(UUID organizationId) {
        return jdbc.sql("""
                        SELECT id, organization_id, rate, created_by, effective_from FROM pricing.vat_rates
                        WHERE organization_id = :organizationId ORDER BY effective_from DESC""").param("organizationId", organizationId).query(VAT).list();
    }

    void insertVat(VatRate vat) {
        jdbc.sql("""
                        INSERT INTO pricing.vat_rates (id, organization_id, rate, created_by, effective_from)
                        VALUES (:id, :organizationId, :rate, :createdBy, :effectiveFrom)""")
                .param("id", vat.id())
                .param("organizationId", vat.organizationId())
                .param("rate", vat.rate())
                .param("createdBy", vat.createdBy())
                .param("effectiveFrom", PricingSql.timestamp(vat.effectiveFrom()))
                .update();
    }

    // Release delays --------------------------------------------------------------------------------------------

    Optional<ReleaseDelay> releaseAt(UUID organizationId, UUID walletId, Instant at) {
        return jdbc.sql("SELECT " + RELEASE_COLUMNS + """
                         FROM pricing.release_delays
                        WHERE organization_id = :organizationId
                            AND coalesce(wallet_id, '00000000-0000-0000-0000-000000000000'::uuid) = :series
                            AND effective_from <= :at
                        ORDER BY effective_from DESC LIMIT 1""")
                .param("organizationId", organizationId)
                .param("series", PricingSql.series(walletId))
                .param("at", PricingSql.timestamp(at))
                .query(RELEASE)
                .optional();
    }

    List<ReleaseDelay> releases(UUID organizationId, UUID walletId) {
        return jdbc.sql("SELECT " + RELEASE_COLUMNS + """
                         FROM pricing.release_delays
                        WHERE organization_id = :organizationId
                            AND coalesce(wallet_id, '00000000-0000-0000-0000-000000000000'::uuid) = :series
                        ORDER BY effective_from DESC""")
                .param("organizationId", organizationId)
                .param("series", PricingSql.series(walletId))
                .query(RELEASE)
                .list();
    }

    void insertRelease(ReleaseDelay release) {
        jdbc.sql("""
                        INSERT INTO pricing.release_delays (id, organization_id, wallet_id, enabled, delay_seconds, created_by,
                            effective_from)
                        VALUES (:id, :organizationId, :walletId, :enabled, :delay, :createdBy, :effectiveFrom)""")
                .param("id", release.id())
                .param("organizationId", release.organizationId())
                .param("walletId", release.walletId(), Types.OTHER)
                .param("enabled", release.enabled())
                .param("delay", release.delaySeconds(), Types.INTEGER)
                .param("createdBy", release.createdBy())
                .param("effectiveFrom", PricingSql.timestamp(release.effectiveFrom()))
                .update();
    }

    // Withholding rules -----------------------------------------------------------------------------------------

    /** The organization's rules, oldest first: the order in which withholdings are cut when they do not fit. */
    List<WithholdingRule> rules(UUID organizationId) {
        return jdbc.sql("""
                        SELECT id, organization_id, tax, created_by, created_at FROM pricing.withholding_rules
                        WHERE organization_id = :organizationId ORDER BY id""").param("organizationId", organizationId).query(RULE).list();
    }

    Optional<WithholdingRule> rule(UUID organizationId, UUID ruleId) {
        return jdbc.sql("""
                        SELECT id, organization_id, tax, created_by, created_at FROM pricing.withholding_rules
                        WHERE organization_id = :organizationId AND id = :id""")
                .param("organizationId", organizationId)
                .param("id", ruleId)
                .query(RULE)
                .optional();
    }

    /** Every version of every rule of the organization, newest first. */
    List<WithholdingVersion> ruleVersions(UUID organizationId) {
        return jdbc.sql("SELECT " + VERSION_COLUMNS + """
                         FROM pricing.withholding_rule_versions
                        WHERE organization_id = :organizationId ORDER BY effective_from DESC, id DESC""")
                .param("organizationId", organizationId)
                .query(VERSION)
                .list();
    }

    /** The version of each rule in force at {@code at}, by rule, oldest rule first. */
    Map<UUID, WithholdingVersion> rulesAt(UUID organizationId, Instant at) {
        Map<UUID, WithholdingVersion> found = new LinkedHashMap<>();
        jdbc.sql("SELECT DISTINCT ON (rule_id) " + VERSION_COLUMNS + """
                         FROM pricing.withholding_rule_versions
                        WHERE organization_id = :organizationId AND effective_from <= :at
                        ORDER BY rule_id, effective_from DESC""")
                .param("organizationId", organizationId)
                .param("at", PricingSql.timestamp(at))
                .query(VERSION)
                .list()
                .forEach(version -> found.put(version.ruleId(), version));
        return found;
    }

    void insertRule(WithholdingRule rule) {
        jdbc.sql("""
                        INSERT INTO pricing.withholding_rules (id, organization_id, tax, created_by, created_at)
                        VALUES (:id, :organizationId, :tax, :createdBy, :createdAt)""")
                .param("id", rule.id())
                .param("organizationId", rule.organizationId())
                .param("tax", rule.tax().code())
                .param("createdBy", rule.createdBy())
                .param("createdAt", PricingSql.timestamp(rule.createdAt()))
                .update();
    }

    void insertRuleVersion(WithholdingVersion version) {
        jdbc.sql("""
                        INSERT INTO pricing.withholding_rule_versions (id, organization_id, rule_id, name, rate, enabled,
                            created_by, effective_from)
                        VALUES (:id, :organizationId, :ruleId, :name, :rate, :enabled, :createdBy, :effectiveFrom)""")
                .param("id", version.id())
                .param("organizationId", version.organizationId())
                .param("ruleId", version.ruleId())
                .param("name", version.name())
                .param("rate", version.rate())
                .param("enabled", version.enabled())
                .param("createdBy", version.createdBy())
                .param("effectiveFrom", PricingSql.timestamp(version.effectiveFrom()))
                .update();
    }

    // Withholding agent -----------------------------------------------------------------------------------------

    Optional<WithholdingAgent> agentAt(UUID organizationId, Instant at) {
        return jdbc.sql("SELECT " + AGENT_COLUMNS + """
                         FROM pricing.withholding_agents
                        WHERE organization_id = :organizationId AND effective_from <= :at
                        ORDER BY effective_from DESC LIMIT 1""")
                .param("organizationId", organizationId)
                .param("at", PricingSql.timestamp(at))
                .query(AGENT)
                .optional();
    }

    List<WithholdingAgent> agents(UUID organizationId) {
        return jdbc.sql("SELECT " + AGENT_COLUMNS + """
                         FROM pricing.withholding_agents
                        WHERE organization_id = :organizationId ORDER BY effective_from DESC""")
                .param("organizationId", organizationId)
                .query(AGENT)
                .list();
    }

    void insertAgent(WithholdingAgent agent) {
        jdbc.sql("""
                        INSERT INTO pricing.withholding_agents (id, organization_id, legal_name, nit, address, city, created_by,
                            effective_from)
                        VALUES (:id, :organizationId, :legalName, :nit, :address, :city, :createdBy, :effectiveFrom)""")
                .param("id", agent.id())
                .param("organizationId", agent.organizationId())
                .param("legalName", agent.legalName())
                .param("nit", agent.nit())
                .param("address", agent.address())
                .param("city", agent.city())
                .param("createdBy", agent.createdBy())
                .param("effectiveFrom", PricingSql.timestamp(agent.effectiveFrom()))
                .update();
    }

    /**
     * The newest instant any version of the organization's prices took effect, if one exists: a change takes effect
     * strictly after it, so that versions are ordered by instant even within one millisecond.
     */
    Optional<Instant> latestChange(UUID organizationId) {
        List<Instant> latest = jdbc.sql("""
                        SELECT max(effective_from) AS latest FROM (
                            SELECT max(effective_from) AS effective_from FROM pricing.fee_tariffs WHERE organization_id = :organizationId
                            UNION ALL SELECT max(effective_from) FROM pricing.vat_rates WHERE organization_id = :organizationId
                            UNION ALL SELECT max(effective_from) FROM pricing.withholding_rule_versions WHERE organization_id = :organizationId
                            UNION ALL SELECT max(effective_from) FROM pricing.release_delays WHERE organization_id = :organizationId
                            UNION ALL SELECT max(effective_from) FROM pricing.withholding_agents WHERE organization_id = :organizationId
                        ) changes""")
                .param("organizationId", organizationId)
                .query((rs, row) -> PricingSql.instant(rs, "latest"))
                .list();
        return latest.isEmpty() ? Optional.empty() : Optional.ofNullable(latest.getFirst());
    }
}
