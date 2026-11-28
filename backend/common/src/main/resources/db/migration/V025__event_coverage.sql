-- Since when the facts of each topic have their events (ADR 115). The outbox began with V016 and V017: the movements of
-- every entry recorded before were written into it then, but the holds, payments and payouts that happened before were
-- not published, and their events start with V017 (see that migration). The rule of events checks strictly only the facts
-- since their topic's events exist; an older fact may have none. A topic with no row here has its events since its first
-- fact (the movements, the reconciliation and the seals). Rows are only ever inserted, by migrations.
CREATE TABLE common.event_coverage (
    topic text        PRIMARY KEY,
    since timestamptz NOT NULL,
    CONSTRAINT event_coverage_topic_format CHECK (topic ~ '^[a-z]+(\.[a-z]+(-[a-z]+)*)+\.v[1-9][0-9]*$')
);

-- The instant V017 was applied: on a database created from scratch, every fact comes after it.
INSERT INTO common.event_coverage (topic, since)
SELECT topic, coalesce(
    (SELECT installed_on AT TIME ZONE 'UTC' FROM public.flyway_schema_history WHERE version = '17'), now())
FROM (VALUES ('ledger.holds.v1'), ('ledger.payments.v1'), ('ledger.payouts.v1')) AS topics (topic);

CREATE FUNCTION common.refuse_change() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% on %.% refused: its rows never change', TG_OP, TG_TABLE_SCHEMA, TG_TABLE_NAME
        USING ERRCODE = 'restrict_violation';
END
$$;

CREATE TRIGGER event_coverage_insert_only BEFORE UPDATE OR DELETE ON common.event_coverage
    FOR EACH ROW EXECUTE FUNCTION common.refuse_change();
CREATE TRIGGER event_coverage_no_truncate BEFORE TRUNCATE ON common.event_coverage
    FOR EACH STATEMENT EXECUTE FUNCTION common.refuse_truncate();
