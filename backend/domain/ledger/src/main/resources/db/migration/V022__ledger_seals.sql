-- The sealed ledger (ADR 106 to 109). Every entry ends in one seal of its organization, and only in one. A seal takes,
-- under its organization's chain lock, the entries no seal holds yet that its transaction sees, whatever their
-- identifiers (lots by membership, not by ranges): an entry that commits later goes to the next seal, so none is left
-- out for committing out of order. Of each entry it keeps the SHA-256 of its canonical form (every field and every line,
-- in a fixed form with a version), and of itself the SHA-256 of those digests in the order of the entries' identifiers
-- and a fingerprint chained to the previous seal's. Seals are only ever inserted.
--
-- What it gives: evidence of alteration. It shows later that a sealed entry did not change; it does not prevent changing
-- it, it is no digital signature, it carries no third party's timestamp nor any external anchor, and it does not detect
-- someone who controls the database, rewrites the whole chain and is not faced with a copy of the last fingerprint
-- (each seal also leaves as an event of a topic that never expires, ADR 108). Sealing reads entries without locking them
-- and never takes a lock of the money path.

-- The head of each organization's chain. A sealer locks it first (FOR UPDATE), so two sealers of one organization take
-- turns and never number two seals alike; nothing else locks it.
CREATE TABLE ledger.seal_chains (
    organization_id   uuid        PRIMARY KEY,
    last_number       bigint      NOT NULL DEFAULT 0,
    last_chain_sha256 bytea,
    last_sealed_at    timestamptz,
    CONSTRAINT seal_chains_number CHECK (last_number >= 0),
    CONSTRAINT seal_chains_head CHECK ((last_number = 0) = (last_chain_sha256 IS NULL)
        AND (last_number = 0) = (last_sealed_at IS NULL)),
    CONSTRAINT seal_chains_sha256 CHECK (octet_length(last_chain_sha256) = 32)
);

-- A seal: its number in the organization (consecutive from 1, each one naming the one before and its fingerprint), what
-- it covers (how many entries and lines, the first and last entry, the list of entries in identifier order and the digest
-- of each), the SHA-256 of those digests, and the chained fingerprint of the whole seal.
CREATE TABLE ledger.seals (
    organization_id uuid        NOT NULL,
    number          bigint      NOT NULL,
    previous_number bigint,
    previous_sha256 bytea,
    format_version  smallint    NOT NULL,
    sealed_at       timestamptz NOT NULL,
    sealed_by       uuid        NOT NULL,
    entry_count     integer     NOT NULL,
    line_count      integer     NOT NULL,
    first_entry_id  uuid        NOT NULL,
    last_entry_id   uuid        NOT NULL,
    entry_ids       uuid[]      NOT NULL,
    entry_digests   bytea       NOT NULL,
    entries_sha256  bytea       NOT NULL,
    chain_sha256    bytea       NOT NULL,
    CONSTRAINT seals_pkey PRIMARY KEY (organization_id, number),
    CONSTRAINT seals_number_range CHECK (number >= 1),
    -- The first seal names none; every other one names the seal right before it and that seal's fingerprint.
    CONSTRAINT seals_follow_previous CHECK ((number = 1 AND previous_number IS NULL AND previous_sha256 IS NULL)
        OR (number > 1 AND previous_number = number - 1 AND octet_length(previous_sha256) = 32)),
    CONSTRAINT seals_chain_key UNIQUE (organization_id, number, chain_sha256),
    CONSTRAINT seals_previous_fk FOREIGN KEY (organization_id, previous_number, previous_sha256)
        REFERENCES ledger.seals (organization_id, number, chain_sha256),
    CONSTRAINT seals_format_known CHECK (format_version = 1),
    -- At most 5000 entries, so that the totals of a seal fit a bigint whatever the entries hold.
    CONSTRAINT seals_counts CHECK (entry_count BETWEEN 1 AND 5000 AND line_count >= 2 * entry_count),
    CONSTRAINT seals_entry_list CHECK (cardinality(entry_ids) = entry_count AND entry_ids[1] = first_entry_id
        AND entry_ids[entry_count] = last_entry_id AND first_entry_id <= last_entry_id),
    CONSTRAINT seals_entry_digests CHECK (octet_length(entry_digests) = 32 * entry_count),
    CONSTRAINT seals_entries_fingerprint CHECK (entries_sha256 = sha256(entry_digests)),
    CONSTRAINT seals_chain_sha256 CHECK (octet_length(chain_sha256) = 32)
);

-- What a seal's entries move, per currency: debits equal credits, as in every entry.
CREATE TABLE ledger.seal_totals (
    organization_id uuid   NOT NULL,
    seal_number     bigint NOT NULL,
    currency        text   NOT NULL,
    debits          bigint NOT NULL,
    credits         bigint NOT NULL,
    CONSTRAINT seal_totals_pkey PRIMARY KEY (organization_id, seal_number, currency),
    CONSTRAINT seal_totals_seal_fk FOREIGN KEY (organization_id, seal_number) REFERENCES ledger.seals (organization_id, number),
    CONSTRAINT seal_totals_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT seal_totals_balanced CHECK (debits = credits AND debits > 0)
);

-- Which seal holds each entry: one row per entry, so an entry is in one seal and only one. The entry must exist in the
-- seal's organization, with its line count.
CREATE TABLE ledger.sealed_entries (
    entry_id        uuid     PRIMARY KEY,
    organization_id uuid     NOT NULL,
    line_count      smallint NOT NULL,
    seal_number     bigint   NOT NULL,
    CONSTRAINT sealed_entries_entry_fk FOREIGN KEY (organization_id, entry_id, line_count)
        REFERENCES ledger.entries (organization_id, id, line_count),
    CONSTRAINT sealed_entries_seal_fk FOREIGN KEY (organization_id, seal_number) REFERENCES ledger.seals (organization_id, number)
);

CREATE INDEX sealed_entries_seal_idx ON ledger.sealed_entries (organization_id, seal_number);

-- When its transaction commits, a seal holds exactly the entries it lists, with their lines, and its totals are what
-- those lines move in each currency.
CREATE FUNCTION ledger.check_seal() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    members   uuid[];
    lines     bigint;
    mismatch  text;
BEGIN
    SELECT coalesce(array_agg(s.entry_id ORDER BY s.entry_id), ARRAY[]::uuid[]), coalesce(sum(s.line_count), 0)
        INTO members, lines
        FROM ledger.sealed_entries s
        WHERE s.organization_id = NEW.organization_id AND s.seal_number = NEW.number;
    IF members <> NEW.entry_ids OR lines <> NEW.line_count THEN
        RAISE EXCEPTION 'seal % of organization % lists % entries and % lines, but holds % and %', NEW.number,
            NEW.organization_id, NEW.entry_count, NEW.line_count, cardinality(members), lines
            USING ERRCODE = 'check_violation';
    END IF;
    SELECT coalesce(m.currency, t.currency) INTO mismatch
        FROM (SELECT l.currency, sum(l.amount) FILTER (WHERE l.side = 'debit') AS debits,
                     sum(l.amount) FILTER (WHERE l.side = 'credit') AS credits
              FROM ledger.entry_lines l WHERE l.entry_id = ANY (NEW.entry_ids) GROUP BY l.currency) m
        FULL JOIN (SELECT currency, debits, credits FROM ledger.seal_totals
                   WHERE organization_id = NEW.organization_id AND seal_number = NEW.number) t
            ON t.currency = m.currency
        WHERE m.debits IS DISTINCT FROM t.debits OR m.credits IS DISTINCT FROM t.credits
        LIMIT 1;
    IF FOUND THEN
        RAISE EXCEPTION 'the totals of seal % of organization % do not match its entries in %', NEW.number,
            NEW.organization_id, mismatch USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE CONSTRAINT TRIGGER seals_checked AFTER INSERT ON ledger.seals
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION ledger.check_seal();

-- The head only moves forward, one seal at a time, and is never deleted.
CREATE FUNCTION ledger.keep_seal_chain() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'the seal chain of organization % is never deleted', OLD.organization_id
            USING ERRCODE = 'restrict_violation';
    END IF;
    IF NEW.organization_id <> OLD.organization_id OR NEW.last_number <> OLD.last_number + 1 THEN
        RAISE EXCEPTION 'the seal chain of organization % moves one seal at a time', OLD.organization_id
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER seal_chains_keep AFTER UPDATE OR DELETE ON ledger.seal_chains
    FOR EACH ROW EXECUTE FUNCTION ledger.keep_seal_chain();
CREATE TRIGGER seals_insert_only BEFORE UPDATE OR DELETE ON ledger.seals
    FOR EACH ROW EXECUTE FUNCTION ledger.refuse_change();
CREATE TRIGGER seal_totals_insert_only BEFORE UPDATE OR DELETE ON ledger.seal_totals
    FOR EACH ROW EXECUTE FUNCTION ledger.refuse_change();
CREATE TRIGGER sealed_entries_insert_only BEFORE UPDATE OR DELETE ON ledger.sealed_entries
    FOR EACH ROW EXECUTE FUNCTION ledger.refuse_change();

CREATE TRIGGER seal_chains_no_truncate BEFORE TRUNCATE ON ledger.seal_chains
    FOR EACH STATEMENT EXECUTE FUNCTION ledger.refuse_truncate();
CREATE TRIGGER seals_no_truncate BEFORE TRUNCATE ON ledger.seals
    FOR EACH STATEMENT EXECUTE FUNCTION ledger.refuse_truncate();
CREATE TRIGGER seal_totals_no_truncate BEFORE TRUNCATE ON ledger.seal_totals
    FOR EACH STATEMENT EXECUTE FUNCTION ledger.refuse_truncate();
CREATE TRIGGER sealed_entries_no_truncate BEFORE TRUNCATE ON ledger.sealed_entries
    FOR EACH STATEMENT EXECUTE FUNCTION ledger.refuse_truncate();
