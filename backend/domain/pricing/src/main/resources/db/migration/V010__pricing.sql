-- Pricing: what an organization charges on the incoming payments its merchants receive, and what each payment was
-- charged. Prices are versions that take effect from an instant and are never changed or removed: a change is a new
-- version, valid for the payments credited after it (ADR 49). For every payment credited to a wallet, the charges it
-- paid are written once, with the base, the rate and the version each came from, and never change, whatever the
-- prices do afterwards; a return undoes them once (ADR 50, 55).
--
-- Rates are integers in thousandths of a percent: 1200 is 1.2 %, 19000 is 19 %, 100000 is 100 %. Amounts are
-- integers of the minor unit (ADR 25). The schema reads no table of the payments module: a payment is known here by
-- its identifier only. What the database can guarantee, it guarantees: a payment's amount equals its net plus its
-- charges, its charges are undone at most once, versions never change, and the withholding rules that are on add up
-- to at most 100 % and are at most ten.

CREATE SCHEMA pricing;

-- Rows of this schema are never deleted, and only the columns named as trigger arguments may change.
CREATE FUNCTION pricing.refuse_changes() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    mutable text[];
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'rows of %.% are never deleted', TG_TABLE_SCHEMA, TG_TABLE_NAME
            USING ERRCODE = 'restrict_violation';
    END IF;
    mutable := coalesce(TG_ARGV, '{}');
    IF (to_jsonb(NEW) - mutable) IS DISTINCT FROM (to_jsonb(OLD) - mutable) THEN
        RAISE EXCEPTION 'in %.% only these columns may change: %', TG_TABLE_SCHEMA, TG_TABLE_NAME,
            coalesce(nullif(array_to_string(mutable, ', '), ''), 'none')
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE FUNCTION pricing.refuse_truncate() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '%.% is never truncated', TG_TABLE_SCHEMA, TG_TABLE_NAME USING ERRCODE = 'restrict_violation';
END
$$;

-- The fee on incoming payments, per organization and rail (today only the instant-payment rail): the organization's
-- default when wallet_id is empty, a merchant's exception (which replaces the default entirely) when it names the
-- merchant's wallet. A fee is rate % of the payment's amount, rounded half up, plus fixed_amount, kept within
-- minimum_amount and maximum_amount when they are given. A version that is not enabled ends the tariff: from then on
-- the organization charges no fee (its default), or the merchant pays the default again (an exception).
CREATE TABLE pricing.fee_tariffs (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL REFERENCES identity.organizations (id),
    rail            text        NOT NULL,
    wallet_id       uuid,
    enabled         boolean     NOT NULL,
    rate            integer,
    fixed_amount    bigint,
    minimum_amount  bigint,
    maximum_amount  bigint,
    created_by      uuid        NOT NULL,
    effective_from  timestamptz NOT NULL,
    CONSTRAINT fee_tariffs_wallet_fk FOREIGN KEY (organization_id, wallet_id)
        REFERENCES accounts.wallets (organization_id, id),
    CONSTRAINT fee_tariffs_rail_known CHECK (rail IN ('instant')),
    CONSTRAINT fee_tariffs_effective_from_is_id_time CHECK (effective_from = uuid_extract_timestamp(id)),
    CONSTRAINT fee_tariffs_shape CHECK (
        (enabled AND rate IS NOT NULL AND fixed_amount IS NOT NULL)
        OR (NOT enabled AND rate IS NULL AND fixed_amount IS NULL AND minimum_amount IS NULL AND maximum_amount IS NULL)),
    CONSTRAINT fee_tariffs_rate_range CHECK (rate BETWEEN 0 AND 100000),
    CONSTRAINT fee_tariffs_fixed_range CHECK (fixed_amount BETWEEN 0 AND 999999999999999),
    CONSTRAINT fee_tariffs_minimum_range CHECK (minimum_amount BETWEEN 0 AND 999999999999999),
    CONSTRAINT fee_tariffs_maximum_range CHECK (maximum_amount BETWEEN 0 AND 999999999999999),
    CONSTRAINT fee_tariffs_bounds_in_order CHECK (minimum_amount <= maximum_amount),
    -- Target of the charges' foreign key: a charge comes from a tariff of its organization.
    CONSTRAINT fee_tariffs_organization_key UNIQUE (id, organization_id)
);

-- One version per instant in each series (the default of a rail, or one merchant's exception); also the index of
-- the version in force at an instant, the latest one not after it.
CREATE UNIQUE INDEX fee_tariffs_series ON pricing.fee_tariffs
    (organization_id, rail, coalesce(wallet_id, '00000000-0000-0000-0000-000000000000'::uuid), effective_from);

-- The VAT rate on the fee, per organization; it may be zero. Without any version, no VAT is charged.
CREATE TABLE pricing.vat_rates (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL REFERENCES identity.organizations (id),
    rate            integer     NOT NULL,
    created_by      uuid        NOT NULL,
    effective_from  timestamptz NOT NULL,
    CONSTRAINT vat_rates_rate_range CHECK (rate BETWEEN 0 AND 100000),
    CONSTRAINT vat_rates_effective_from_is_id_time CHECK (effective_from = uuid_extract_timestamp(id)),
    CONSTRAINT vat_rates_series UNIQUE (organization_id, effective_from),
    CONSTRAINT vat_rates_organization_key UNIQUE (id, organization_id)
);

-- What the organization says of itself as withholding agent, for its certificates: legal name, NIT with its check
-- digit (checked by the API with the DIAN's algorithm, as holders' NITs are), address and city. Its versions are
-- never removed, so once given the details always exist.
CREATE TABLE pricing.withholding_agents (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL REFERENCES identity.organizations (id),
    legal_name      text        NOT NULL,
    nit             text        NOT NULL,
    address         text        NOT NULL,
    city            text        NOT NULL,
    created_by      uuid        NOT NULL,
    effective_from  timestamptz NOT NULL,
    CONSTRAINT withholding_agents_legal_name_length CHECK (
        char_length(legal_name) BETWEEN 1 AND 200 AND legal_name = btrim(legal_name)),
    CONSTRAINT withholding_agents_nit_format CHECK (nit ~ '^[0-9]{5,15}-[0-9]$'),
    CONSTRAINT withholding_agents_address_length CHECK (char_length(address) BETWEEN 1 AND 200 AND address = btrim(address)),
    CONSTRAINT withholding_agents_city_length CHECK (char_length(city) BETWEEN 1 AND 100 AND city = btrim(city)),
    CONSTRAINT withholding_agents_effective_from_is_id_time CHECK (effective_from = uuid_extract_timestamp(id)),
    CONSTRAINT withholding_agents_series UNIQUE (organization_id, effective_from)
);

-- A withholding rule of an organization. Its tax (income, VAT or ICA) is the label it carries on the certificate,
-- fixed when the rule is created; its name, its rate on the payment's amount and whether it is on are versions.
-- A new organization has none: each organization decides which withholdings apply to it.
CREATE TABLE pricing.withholding_rules (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL REFERENCES identity.organizations (id),
    tax             text        NOT NULL,
    created_by      uuid        NOT NULL,
    created_at      timestamptz NOT NULL,
    CONSTRAINT withholding_rules_tax_known CHECK (tax IN ('income', 'vat', 'ica')),
    CONSTRAINT withholding_rules_created_at_is_id_time CHECK (created_at = uuid_extract_timestamp(id)),
    CONSTRAINT withholding_rules_organization_key UNIQUE (id, organization_id)
);

CREATE TABLE pricing.withholding_rule_versions (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    rule_id         uuid        NOT NULL,
    name            text        NOT NULL,
    rate            integer     NOT NULL,
    enabled         boolean     NOT NULL,
    created_by      uuid        NOT NULL,
    effective_from  timestamptz NOT NULL,
    CONSTRAINT withholding_rule_versions_rule_fk FOREIGN KEY (rule_id, organization_id)
        REFERENCES pricing.withholding_rules (id, organization_id),
    CONSTRAINT withholding_rule_versions_name_length CHECK (char_length(name) BETWEEN 1 AND 120 AND name = btrim(name)),
    CONSTRAINT withholding_rule_versions_rate_range CHECK (rate BETWEEN 1 AND 100000),
    CONSTRAINT withholding_rule_versions_effective_from_is_id_time CHECK (effective_from = uuid_extract_timestamp(id)),
    CONSTRAINT withholding_rule_versions_series UNIQUE (rule_id, effective_from),
    -- Target of the charges' foreign key: a withholding comes from a version of its rule and organization.
    CONSTRAINT withholding_rule_versions_charge_key UNIQUE (id, organization_id, rule_id)
);

CREATE INDEX withholding_rule_versions_organization_idx ON pricing.withholding_rule_versions (organization_id, rule_id, effective_from);

-- When a version is written, the rules that are on in the organization (each rule as its latest version says) are
-- at most ten and their rates add up to at most 100 %, and a rule is switched on only once the organization's
-- withholding agent details exist. Changes of one organization's prices run one at a time under its price lock
-- (ADR 49), so the check at commit sees every other change.
CREATE FUNCTION pricing.check_withholding_rules() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    rules_on integer;
    total    bigint;
BEGIN
    IF NEW.enabled AND NOT EXISTS (SELECT 1 FROM pricing.withholding_agents WHERE organization_id = NEW.organization_id) THEN
        RAISE EXCEPTION 'organization % has no withholding agent details: rule % cannot be switched on',
            NEW.organization_id, NEW.rule_id USING ERRCODE = 'check_violation';
    END IF;
    SELECT count(*), coalesce(sum(rate), 0) INTO rules_on, total
        FROM (SELECT DISTINCT ON (rule_id) rule_id, rate, enabled
              FROM pricing.withholding_rule_versions
              WHERE organization_id = NEW.organization_id
              ORDER BY rule_id, effective_from DESC) latest
        WHERE enabled;
    IF rules_on > 10 OR total > 100000 THEN
        RAISE EXCEPTION 'organization % would have % withholding rules on adding up to % thousandths of a percent',
            NEW.organization_id, rules_on, total USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE CONSTRAINT TRIGGER withholding_rule_versions_checked AFTER INSERT ON pricing.withholding_rule_versions
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION pricing.check_withholding_rules();

-- How long a merchant's money stays apart after a payment is credited: the organization's default for merchants when
-- wallet_id is empty (it always says how long), a merchant's exception when it names the merchant's wallet (an
-- exception that is not enabled sends the merchant back to the default). Zero means available at once; otherwise at
-- least a minute and at most 30 days, the shortest and the longest life of a hold (ADR 30, 54).
CREATE TABLE pricing.release_delays (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL REFERENCES identity.organizations (id),
    wallet_id       uuid,
    enabled         boolean     NOT NULL,
    delay_seconds   integer,
    created_by      uuid        NOT NULL,
    effective_from  timestamptz NOT NULL,
    CONSTRAINT release_delays_wallet_fk FOREIGN KEY (organization_id, wallet_id)
        REFERENCES accounts.wallets (organization_id, id),
    CONSTRAINT release_delays_shape CHECK (enabled = (delay_seconds IS NOT NULL) AND (enabled OR wallet_id IS NOT NULL)),
    CONSTRAINT release_delays_range CHECK (delay_seconds = 0 OR delay_seconds BETWEEN 60 AND 2592000),
    CONSTRAINT release_delays_effective_from_is_id_time CHECK (effective_from = uuid_extract_timestamp(id)),
    CONSTRAINT release_delays_organization_key UNIQUE (id, organization_id)
);

CREATE UNIQUE INDEX release_delays_series ON pricing.release_delays
    (organization_id, coalesce(wallet_id, '00000000-0000-0000-0000-000000000000'::uuid), effective_from);

-- What an incoming payment credited to a wallet was charged, written once in the transaction that credits it and
-- never changed (ADR 50). payment_id is the payment's identifier in the payments module. The amount equals the net
-- the wallet kept plus the charges (checked at commit); customers pay nothing, and only merchants' money is set apart
-- by the release schedule. A completed return undoes the charges once: undone_at and undone_by (the return) are set
-- then, and nothing else ever changes.
CREATE TABLE pricing.payment_charges (
    payment_id            uuid        PRIMARY KEY,
    organization_id       uuid        NOT NULL,
    wallet_id             uuid        NOT NULL,
    holder_kind           text        NOT NULL,
    rail                  text        NOT NULL,
    currency              text        NOT NULL,
    amount                bigint      NOT NULL,
    net_amount            bigint      NOT NULL,
    charge_count          smallint    NOT NULL,
    release_delay_seconds integer     NOT NULL,
    release_delay_id      uuid,
    credited_at           timestamptz NOT NULL,
    undone_at             timestamptz,
    undone_by             uuid,
    CONSTRAINT payment_charges_wallet_fk FOREIGN KEY (organization_id, wallet_id)
        REFERENCES accounts.wallets (organization_id, id),
    CONSTRAINT payment_charges_release_delay_fk FOREIGN KEY (release_delay_id, organization_id)
        REFERENCES pricing.release_delays (id, organization_id),
    CONSTRAINT payment_charges_holder_kind_known CHECK (holder_kind IN ('customer', 'merchant')),
    CONSTRAINT payment_charges_rail_known CHECK (rail IN ('instant')),
    CONSTRAINT payment_charges_currency CHECK (currency = 'COP'),
    CONSTRAINT payment_charges_amount_range CHECK (amount BETWEEN 1 AND 999999999999999),
    CONSTRAINT payment_charges_net_range CHECK (net_amount BETWEEN 0 AND amount),
    -- A fee, its VAT and at most ten withholdings.
    CONSTRAINT payment_charges_count_range CHECK (charge_count BETWEEN 0 AND 12),
    CONSTRAINT payment_charges_release_range CHECK (release_delay_seconds = 0 OR release_delay_seconds BETWEEN 60 AND 2592000),
    CONSTRAINT payment_charges_customers_pay_nothing CHECK (
        holder_kind = 'merchant' OR (charge_count = 0 AND release_delay_seconds = 0 AND release_delay_id IS NULL)),
    CONSTRAINT payment_charges_undone CHECK ((undone_at IS NULL) = (undone_by IS NULL) AND undone_at >= credited_at),
    -- Target of the charges' foreign key: a charge belongs to its payment's organization and count.
    CONSTRAINT payment_charges_line_key UNIQUE (organization_id, payment_id, charge_count)
);

CREATE INDEX payment_charges_organization_idx ON pricing.payment_charges (organization_id, payment_id);
-- The certificate's search: a merchant's payments credited in a year and not returned.
CREATE INDEX payment_charges_certificate_idx ON pricing.payment_charges (wallet_id, credited_at) WHERE undone_at IS NULL;

-- Each charge of a payment, numbered 1 to the payment's count: a fee, the VAT on the fee, or a withholding. The base
-- is the payment's amount (fee, withholdings) or the fee charged (VAT); calculated_amount is what the rate gave and
-- amount what was charged, less when the charges did not fit in the payment (ADR 51). A charge may be zero; the
-- payment's entry then has no line for it. Each charge names the version it came from.
CREATE TABLE pricing.payment_charge_lines (
    payment_id             uuid     NOT NULL,
    line_no                smallint NOT NULL,
    organization_id        uuid     NOT NULL,
    charge_count           smallint NOT NULL,
    concept                text     NOT NULL,
    base                   bigint   NOT NULL,
    rate                   integer  NOT NULL,
    calculated_amount      bigint   NOT NULL,
    amount                 bigint   NOT NULL,
    fee_tariff_id          uuid,
    vat_rate_id            uuid,
    withholding_version_id uuid,
    withholding_rule_id    uuid,
    CONSTRAINT payment_charge_lines_pkey PRIMARY KEY (payment_id, line_no),
    CONSTRAINT payment_charge_lines_payment_fk FOREIGN KEY (organization_id, payment_id, charge_count)
        REFERENCES pricing.payment_charges (organization_id, payment_id, charge_count),
    CONSTRAINT payment_charge_lines_number_in_range CHECK (line_no BETWEEN 1 AND charge_count),
    CONSTRAINT payment_charge_lines_concept_known CHECK (concept IN ('fee', 'vat', 'withholding')),
    CONSTRAINT payment_charge_lines_base_range CHECK (base BETWEEN 0 AND 999999999999999),
    CONSTRAINT payment_charge_lines_rate_range CHECK (rate BETWEEN 0 AND 100000),
    CONSTRAINT payment_charge_lines_amounts CHECK (calculated_amount >= 0 AND amount BETWEEN 0 AND calculated_amount),
    CONSTRAINT payment_charge_lines_fee_fk FOREIGN KEY (fee_tariff_id, organization_id)
        REFERENCES pricing.fee_tariffs (id, organization_id),
    CONSTRAINT payment_charge_lines_vat_fk FOREIGN KEY (vat_rate_id, organization_id)
        REFERENCES pricing.vat_rates (id, organization_id),
    CONSTRAINT payment_charge_lines_withholding_fk FOREIGN KEY (withholding_version_id, organization_id, withholding_rule_id)
        REFERENCES pricing.withholding_rule_versions (id, organization_id, rule_id),
    -- Each charge names the version of its own concept, and only that one.
    CONSTRAINT payment_charge_lines_version CHECK (
        (concept = 'fee') = (fee_tariff_id IS NOT NULL)
        AND (concept = 'vat') = (vat_rate_id IS NOT NULL)
        AND (concept = 'withholding') = (withholding_version_id IS NOT NULL AND withholding_rule_id IS NOT NULL))
);

CREATE INDEX payment_charge_lines_rule_idx ON pricing.payment_charge_lines (withholding_rule_id) WHERE withholding_rule_id IS NOT NULL;

-- Every payment's charges are checked when the transaction commits: all of them are there, at most one fee and one
-- VAT (which needs the fee), and the amount equals the net plus the charges. Once committed with every line, every
-- number up to the count is taken, so no charge can be added later.
CREATE FUNCTION pricing.check_payment_charges() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    found_lines integer;
    charged     bigint;
    fees        integer;
    vats        integer;
BEGIN
    SELECT count(*), coalesce(sum(amount), 0), count(*) FILTER (WHERE concept = 'fee'), count(*) FILTER (WHERE concept = 'vat')
        INTO found_lines, charged, fees, vats
        FROM pricing.payment_charge_lines WHERE payment_id = NEW.payment_id;
    IF found_lines <> NEW.charge_count OR fees > 1 OR vats > fees THEN
        RAISE EXCEPTION 'payment % has % charges (% fees, % VAT) but declares %', NEW.payment_id, found_lines, fees,
            vats, NEW.charge_count USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.amount <> NEW.net_amount + charged THEN
        RAISE EXCEPTION 'payment % of % is not its net % plus its charges %', NEW.payment_id, NEW.amount,
            NEW.net_amount, charged USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE CONSTRAINT TRIGGER payment_charges_checked AFTER INSERT ON pricing.payment_charges
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION pricing.check_payment_charges();

-- Charges are undone once: undone_at and undone_by go from empty to set, and nothing else of the row changes.
CREATE FUNCTION pricing.undo_charges_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.undone_at IS NOT NULL THEN
        RAISE EXCEPTION 'the charges of payment % were undone already', OLD.payment_id USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER payment_charges_undone_once AFTER UPDATE ON pricing.payment_charges
    FOR EACH ROW EXECUTE FUNCTION pricing.undo_charges_once();
CREATE TRIGGER payment_charges_keep AFTER UPDATE OR DELETE ON pricing.payment_charges
    FOR EACH ROW EXECUTE FUNCTION pricing.refuse_changes('undone_at', 'undone_by');

-- Versions and charges are append-only.
CREATE TRIGGER fee_tariffs_keep AFTER UPDATE OR DELETE ON pricing.fee_tariffs
    FOR EACH ROW EXECUTE FUNCTION pricing.refuse_changes();
CREATE TRIGGER vat_rates_keep AFTER UPDATE OR DELETE ON pricing.vat_rates
    FOR EACH ROW EXECUTE FUNCTION pricing.refuse_changes();
CREATE TRIGGER withholding_agents_keep AFTER UPDATE OR DELETE ON pricing.withholding_agents
    FOR EACH ROW EXECUTE FUNCTION pricing.refuse_changes();
CREATE TRIGGER withholding_rules_keep AFTER UPDATE OR DELETE ON pricing.withholding_rules
    FOR EACH ROW EXECUTE FUNCTION pricing.refuse_changes();
CREATE TRIGGER withholding_rule_versions_keep AFTER UPDATE OR DELETE ON pricing.withholding_rule_versions
    FOR EACH ROW EXECUTE FUNCTION pricing.refuse_changes();
CREATE TRIGGER release_delays_keep AFTER UPDATE OR DELETE ON pricing.release_delays
    FOR EACH ROW EXECUTE FUNCTION pricing.refuse_changes();
CREATE TRIGGER payment_charge_lines_keep AFTER UPDATE OR DELETE ON pricing.payment_charge_lines
    FOR EACH ROW EXECUTE FUNCTION pricing.refuse_changes();

CREATE TRIGGER fee_tariffs_no_truncate BEFORE TRUNCATE ON pricing.fee_tariffs
    FOR EACH STATEMENT EXECUTE FUNCTION pricing.refuse_truncate();
CREATE TRIGGER vat_rates_no_truncate BEFORE TRUNCATE ON pricing.vat_rates
    FOR EACH STATEMENT EXECUTE FUNCTION pricing.refuse_truncate();
CREATE TRIGGER withholding_agents_no_truncate BEFORE TRUNCATE ON pricing.withholding_agents
    FOR EACH STATEMENT EXECUTE FUNCTION pricing.refuse_truncate();
CREATE TRIGGER withholding_rules_no_truncate BEFORE TRUNCATE ON pricing.withholding_rules
    FOR EACH STATEMENT EXECUTE FUNCTION pricing.refuse_truncate();
CREATE TRIGGER withholding_rule_versions_no_truncate BEFORE TRUNCATE ON pricing.withholding_rule_versions
    FOR EACH STATEMENT EXECUTE FUNCTION pricing.refuse_truncate();
CREATE TRIGGER release_delays_no_truncate BEFORE TRUNCATE ON pricing.release_delays
    FOR EACH STATEMENT EXECUTE FUNCTION pricing.refuse_truncate();
CREATE TRIGGER payment_charges_no_truncate BEFORE TRUNCATE ON pricing.payment_charges
    FOR EACH STATEMENT EXECUTE FUNCTION pricing.refuse_truncate();
CREATE TRIGGER payment_charge_lines_no_truncate BEFORE TRUNCATE ON pricing.payment_charge_lines
    FOR EACH STATEMENT EXECUTE FUNCTION pricing.refuse_truncate();
