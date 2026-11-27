-- The ledger's events and its movements projection (ADR 71, 79).
--
-- 1. The movements projection: every movement of every account, as the worker reads it from the movements topic. It
--    is derived data: it holds nothing that is not in the events, it is deleted and rebuilt from the start of the topic
--    by an operation of the worker, and nothing else refers to it. It has no foreign key to the ledger's tables, on
--    purpose: it is built from the events alone. What it guarantees, it guarantees by its key: a movement once.
--
-- 2. The movements of every entry recorded before this migration are written into the outbox, in the order of their
--    entries and lines, so that the projection comes out complete. Holds, payments and payouts that happened before
--    this migration are not published: their events start with it.

CREATE TABLE ledger.movements (
    entry_id          uuid        NOT NULL,
    line_no           smallint    NOT NULL,
    organization_id   uuid        NOT NULL,
    account_id        uuid        NOT NULL,
    side              text        NOT NULL,
    amount            bigint      NOT NULL,
    currency          text        NOT NULL,
    entry_kind        text        NOT NULL,
    origin_type       text,
    origin_id         uuid,
    reverses_entry_id uuid,
    recorded_at       timestamptz NOT NULL,
    -- The event the movement was read from.
    event_id          uuid        NOT NULL,
    CONSTRAINT movements_pkey PRIMARY KEY (entry_id, line_no),
    CONSTRAINT movements_side_known CHECK (side IN ('debit', 'credit')),
    CONSTRAINT movements_amount_range CHECK (amount BETWEEN 1 AND 999999999999999),
    CONSTRAINT movements_origin_complete CHECK ((origin_type IS NULL) = (origin_id IS NULL))
);

-- The movements of one account in the order of its entries and lines, with what a running balance needs.
CREATE INDEX movements_account_idx ON ledger.movements (account_id, entry_id, line_no) INCLUDE (side, amount);

-- Where the projection stands: ready, or rebuilding from the start of the topic since rebuild_started_at, until the
-- consumer reaches the end offsets the topic had then (rebuild_targets, partition to offset, in JSON).
CREATE TABLE ledger.movements_projection (
    name                text        PRIMARY KEY,
    status              text        NOT NULL,
    generation          integer     NOT NULL,
    rebuild_started_at  timestamptz,
    rebuild_finished_at timestamptz,
    rebuild_targets     text,
    CONSTRAINT movements_projection_one CHECK (name = 'movements'),
    CONSTRAINT movements_projection_status_known CHECK (status IN ('ready', 'rebuilding')),
    CONSTRAINT movements_projection_generation CHECK (generation >= 0)
);

INSERT INTO ledger.movements_projection (name, status, generation) VALUES ('movements', 'ready', 0);

-- 2. The movements of the entries recorded so far, one event per line, through the outbox's own function. Each event's
-- identifier is a UUID version 7 of its entry's instant, as the code gives it; its body has the shape of
-- movement.recorded, version 1 (docs/events). They carry no trace context: no request produced them now. The calls run
-- after the sort, in the order of entries and lines, so the outbox's positions follow that order.
WITH recorded AS MATERIALIZED (
    SELECT uuidv7(e.recorded_at - clock_timestamp()) AS event_id, e.id AS entry_id, e.organization_id, e.kind,
           e.line_count, e.origin_type, e.origin_id, e.reverses_entry_id, e.recorded_at, l.line_no, l.account_id, l.side,
           l.amount, l.currency,
           to_char(e.recorded_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.MS"Z"') AS instant
    FROM ledger.entries e
    JOIN ledger.entry_lines l ON l.entry_id = e.id
)
SELECT common.append_event(
           r.event_id,
           'ledger.movements.v1',
           'movement.recorded',
           1::smallint,
           r.organization_id,
           r.account_id,
           r.recorded_at,
           NULL,
           json_build_object(
               'id', r.event_id,
               'type', 'movement.recorded',
               'schemaVersion', 1,
               'occurredAt', r.instant,
               'organizationId', r.organization_id,
               'key', r.account_id,
               'traceparent', NULL,
               'data', json_build_object(
                   'entryId', r.entry_id,
                   'lineNumber', r.line_no,
                   'lineCount', r.line_count,
                   'accountId', r.account_id,
                   'side', r.side,
                   'amount', r.amount,
                   'currency', r.currency,
                   'entryKind', r.kind,
                   'origin', CASE WHEN r.origin_type IS NULL THEN NULL
                                  ELSE json_build_object('type', r.origin_type, 'id', r.origin_id) END,
                   'reverses', r.reverses_entry_id,
                   'recordedAt', r.instant))::text)
FROM recorded r
ORDER BY r.entry_id, r.line_no;
