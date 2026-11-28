-- Rules of pricing that a NULL got past (ADR 134).
--
-- A CHECK passes when its expression is NULL:
-- 1. payment_charge_lines_version read (concept = 'withholding') = (version IS NOT NULL AND rule IS NOT NULL), so a fee or
--    VAT line could carry one of the two, and payment_charge_lines_withholding_fk, a key of several columns, is not
--    checked when one of them is NULL.
-- 2. uuid_extract_timestamp answers NULL for an identifier that is neither version 1 nor 7, so a version with such an
--    identifier passed with any instant.
ALTER TABLE pricing.payment_charge_lines
    DROP CONSTRAINT payment_charge_lines_version,
    ADD CONSTRAINT payment_charge_lines_version CHECK (
        (concept = 'fee') = (fee_tariff_id IS NOT NULL)
        AND (concept = 'vat') = (vat_rate_id IS NOT NULL)
        AND (concept = 'withholding') = (withholding_version_id IS NOT NULL)
        AND (concept = 'withholding') = (withholding_rule_id IS NOT NULL));

ALTER TABLE pricing.fee_tariffs
    DROP CONSTRAINT fee_tariffs_effective_from_is_id_time,
    ADD CONSTRAINT fee_tariffs_effective_from_is_id_time
        CHECK (effective_from IS NOT DISTINCT FROM uuid_extract_timestamp(id));
ALTER TABLE pricing.vat_rates
    DROP CONSTRAINT vat_rates_effective_from_is_id_time,
    ADD CONSTRAINT vat_rates_effective_from_is_id_time
        CHECK (effective_from IS NOT DISTINCT FROM uuid_extract_timestamp(id));
ALTER TABLE pricing.withholding_agents
    DROP CONSTRAINT withholding_agents_effective_from_is_id_time,
    ADD CONSTRAINT withholding_agents_effective_from_is_id_time
        CHECK (effective_from IS NOT DISTINCT FROM uuid_extract_timestamp(id));
ALTER TABLE pricing.withholding_rules
    DROP CONSTRAINT withholding_rules_created_at_is_id_time,
    ADD CONSTRAINT withholding_rules_created_at_is_id_time
        CHECK (created_at IS NOT DISTINCT FROM uuid_extract_timestamp(id));
ALTER TABLE pricing.withholding_rule_versions
    DROP CONSTRAINT withholding_rule_versions_effective_from_is_id_time,
    ADD CONSTRAINT withholding_rule_versions_effective_from_is_id_time
        CHECK (effective_from IS NOT DISTINCT FROM uuid_extract_timestamp(id));
ALTER TABLE pricing.release_delays
    DROP CONSTRAINT release_delays_effective_from_is_id_time,
    ADD CONSTRAINT release_delays_effective_from_is_id_time
        CHECK (effective_from IS NOT DISTINCT FROM uuid_extract_timestamp(id));
