-- The simulated rail's settlement day and the settlement file it publishes to each participant (ADR 88 to 90, 97).
--
-- The rail settles every transfer and every return one by one and at once, as before. What is new is a settlement date
-- that moves only when someone closes the day, from the simulator's API or the panel: one calendar day per close, with
-- no hours and no holidays. Each transfer and each return a ledger participant settles is written here with the date in
-- force at the instant it settled. Closing the day builds, for every ledger participant, the file of that date: the
-- statement of its own position for the day (a camt.053.001.08, BankToCustomerStatement, written by the simulator's own
-- code from the public definitions), with a line for each transfer it received and each return it sent; it is written
-- once, with its SHA-256, and left in the participant's mailbox. This is not a deferred net settlement: the rail still
-- settled each operation gross and at once; the file only tells the participant what was settled. Everything here is
-- synthetic.
--
-- The tables of transfers and returns keep the triggers that refuse to change them: the settlement date of each one is
-- not a column of theirs but a row of rail.settlements, written in the transaction that settles it, and once, below, for
-- everything settled before this migration (with the first date, today in Colombia).

-- Rows of the tables below are never deleted, and only the columns named as trigger arguments may change.
CREATE FUNCTION rail.keep_rows() RETURNS trigger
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

-- The settlement date: one row. Every settlement reads it under a shared lock and every close holds it exclusively, so
-- an operation settles either before a close (and is in that day's file) or after it (and is in the next day's), never
-- in both and never in neither.
CREATE TABLE rail.settlement_day (
    id              boolean     PRIMARY KEY DEFAULT true,
    settlement_date date        NOT NULL,
    closes          integer     NOT NULL DEFAULT 0,
    updated_at      timestamptz NOT NULL,
    CONSTRAINT settlement_day_one_row CHECK (id),
    CONSTRAINT settlement_day_closes CHECK (closes >= 0)
);

INSERT INTO rail.settlement_day (settlement_date, updated_at)
SELECT (now() AT TIME ZONE 'America/Bogota')::date, clock_timestamp();

-- What the rail settled for each ledger participant: a transfer it received (a credit, its reference the rail's
-- transaction identifier) or a return it sent (a debit, its reference the identifier the participant gave the return),
-- with the settlement date in force when it settled. Written once, in the transaction that settles it.
CREATE TABLE rail.settlements (
    id                      uuid        PRIMARY KEY,
    participant_id          text        NOT NULL REFERENCES rail.participants (id),
    kind                    text        NOT NULL,
    transfer_id             uuid        NOT NULL REFERENCES rail.transfers (id),
    return_id               uuid        REFERENCES rail.returns (id),
    direction               text        NOT NULL,
    amount                  bigint      NOT NULL,
    currency                text        NOT NULL,
    reference               text        NOT NULL,
    end_to_end_id           text,
    original_transaction_id text,
    settlement_date         date        NOT NULL,
    settled_at              timestamptz NOT NULL,
    CONSTRAINT settlements_kind_known CHECK (kind IN ('transfer', 'return')),
    CONSTRAINT settlements_transfer_shape CHECK (kind <> 'transfer'
        OR (direction = 'credit' AND return_id IS NULL AND reference = transfer_id::text AND original_transaction_id IS NULL)),
    CONSTRAINT settlements_return_shape CHECK (kind <> 'return'
        OR (direction = 'debit' AND return_id IS NOT NULL AND original_transaction_id = transfer_id::text)),
    CONSTRAINT settlements_amount_range CHECK (amount BETWEEN 1 AND 999999999999999),
    CONSTRAINT settlements_currency CHECK (currency = 'COP')
);

CREATE UNIQUE INDEX settlements_transfer_once ON rail.settlements (transfer_id) WHERE kind = 'transfer';
CREATE UNIQUE INDEX settlements_return_once ON rail.settlements (return_id) WHERE kind = 'return';
CREATE INDEX settlements_day_idx ON rail.settlements (participant_id, settlement_date, reference);

-- Everything the ledger participants settled before this migration, with the first settlement date.
INSERT INTO rail.settlements (id, participant_id, kind, transfer_id, return_id, direction, amount, currency, reference,
    end_to_end_id, original_transaction_id, settlement_date, settled_at)
SELECT uuidv7(t.resolved_at - clock_timestamp()), t.creditor_participant, 'transfer', t.id, NULL, 'credit', t.amount,
       t.currency, t.id::text, t.end_to_end_id, NULL, d.settlement_date, t.resolved_at
FROM rail.transfers t
JOIN rail.participants p ON p.id = t.creditor_participant AND p.kind = 'ledger'
CROSS JOIN rail.settlement_day d
WHERE t.status = 'settled'
ORDER BY t.resolved_at, t.id;

INSERT INTO rail.settlements (id, participant_id, kind, transfer_id, return_id, direction, amount, currency, reference,
    end_to_end_id, original_transaction_id, settlement_date, settled_at)
SELECT uuidv7(r.received_at - clock_timestamp()), r.participant_id, 'return', r.transfer_id, r.id, 'debit', r.amount,
       r.currency, r.return_id, NULL, r.transfer_id::text, d.settlement_date, r.received_at
FROM rail.returns r
JOIN rail.participants p ON p.id = r.participant_id AND p.kind = 'ledger'
CROSS JOIN rail.settlement_day d
WHERE r.status = 'settled'
ORDER BY r.received_at, r.id;

-- The settlement files: one per ledger participant and settlement date, numbered from 1 per participant without gaps.
-- Each opens at the closing balance of the one before (zero for the first) and closes at the opening plus its credits
-- minus its debits: the participant's position as the file tells it. Written once, at the close, with its SHA-256.
CREATE TABLE rail.statements (
    id              uuid        PRIMARY KEY,
    participant_id  text        NOT NULL REFERENCES rail.participants (id),
    sequence        integer     NOT NULL,
    settlement_date date        NOT NULL,
    message_id      text        NOT NULL,
    period_from     timestamptz NOT NULL,
    period_to       timestamptz NOT NULL,
    opening_balance bigint      NOT NULL,
    closing_balance bigint      NOT NULL,
    credit_count    integer     NOT NULL,
    credit_sum      bigint      NOT NULL,
    debit_count     integer     NOT NULL,
    debit_sum       bigint      NOT NULL,
    content         bytea       NOT NULL,
    sha256          bytea       NOT NULL,
    created_at      timestamptz NOT NULL,
    CONSTRAINT statements_sequence_unique UNIQUE (participant_id, sequence),
    CONSTRAINT statements_date_unique UNIQUE (participant_id, settlement_date),
    CONSTRAINT statements_message_unique UNIQUE (message_id),
    CONSTRAINT statements_sequence_positive CHECK (sequence >= 1),
    CONSTRAINT statements_period CHECK (period_to > period_from),
    CONSTRAINT statements_counts CHECK (credit_count >= 0 AND debit_count >= 0 AND credit_sum >= 0 AND debit_sum >= 0),
    CONSTRAINT statements_closing CHECK (closing_balance = opening_balance + credit_sum - debit_sum),
    CONSTRAINT statements_fingerprint CHECK (sha256 = sha256(content))
);

-- A file follows the one before it: its number is the next one and its opening balance is the one before's closing.
CREATE FUNCTION rail.check_statement() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    previous rail.statements%ROWTYPE;
BEGIN
    IF NEW.sequence = 1 THEN
        IF NEW.opening_balance <> 0 THEN
            RAISE EXCEPTION 'the first file of % opens at %, not at zero', NEW.participant_id, NEW.opening_balance
                USING ERRCODE = 'check_violation';
        END IF;
        RETURN NULL;
    END IF;
    SELECT * INTO previous FROM rail.statements WHERE participant_id = NEW.participant_id AND sequence = NEW.sequence - 1;
    IF NOT FOUND OR previous.closing_balance <> NEW.opening_balance OR previous.period_to <> NEW.period_from
            OR previous.settlement_date >= NEW.settlement_date THEN
        RAISE EXCEPTION 'file % of % does not follow file %', NEW.sequence, NEW.participant_id, NEW.sequence - 1
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER statements_follow AFTER INSERT ON rail.statements FOR EACH ROW EXECUTE FUNCTION rail.check_statement();

-- The lines of each file, as written: each settlement in one file at most (its copy, when a duplicate line was put,
-- is marked), and a line with no settlement is a phantom the simulator put.
CREATE TABLE rail.statement_lines (
    statement_id            uuid        NOT NULL REFERENCES rail.statements (id),
    line_no                 integer     NOT NULL,
    settlement_id           uuid        REFERENCES rail.settlements (id),
    copy                    boolean     NOT NULL DEFAULT false,
    kind                    text        NOT NULL,
    direction               text        NOT NULL,
    amount                  bigint      NOT NULL,
    reference               text        NOT NULL,
    end_to_end_id           text,
    original_transaction_id text,
    settlement_date         date        NOT NULL,
    settled_at              timestamptz NOT NULL,
    CONSTRAINT statement_lines_pkey PRIMARY KEY (statement_id, line_no),
    CONSTRAINT statement_lines_number CHECK (line_no >= 1),
    CONSTRAINT statement_lines_kind_known CHECK (kind IN ('transfer', 'return')),
    CONSTRAINT statement_lines_direction CHECK ((kind = 'transfer') = (direction = 'credit')),
    CONSTRAINT statement_lines_amount_range CHECK (amount BETWEEN 1 AND 999999999999999),
    CONSTRAINT statement_lines_copy CHECK (NOT copy OR settlement_id IS NOT NULL)
);

CREATE UNIQUE INDEX statement_lines_settlement_once ON rail.statement_lines (settlement_id)
    WHERE settlement_id IS NOT NULL AND NOT copy;

-- What was asked for the next file of each participant, taken by the close that builds it: how many lines of each of
-- the five kinds of difference the simulator puts in it on purpose.
CREATE TABLE rail.statement_requests (
    participant_id text        PRIMARY KEY REFERENCES rail.participants (id),
    omitted        integer     NOT NULL DEFAULT 0,
    phantom        integer     NOT NULL DEFAULT 0,
    altered        integer     NOT NULL DEFAULT 0,
    duplicate      integer     NOT NULL DEFAULT 0,
    late           integer     NOT NULL DEFAULT 0,
    requested_at   timestamptz NOT NULL,
    CONSTRAINT statement_requests_range CHECK (omitted BETWEEN 0 AND 50 AND phantom BETWEEN 0 AND 50
        AND altered BETWEEN 0 AND 50 AND duplicate BETWEEN 0 AND 50 AND late BETWEEN 0 AND 50)
);

-- Every difference the simulator put in a file, or could not put because no line was left for it: its kind, the line
-- it took (by its reference and settlement), what the rail settled and what the file says. Late lines appear in the
-- participant's next file, with their original settlement date.
CREATE TABLE rail.statement_differences (
    id             uuid        PRIMARY KEY,
    statement_id   uuid        NOT NULL REFERENCES rail.statements (id),
    participant_id text        NOT NULL REFERENCES rail.participants (id),
    kind           text        NOT NULL,
    applied        boolean     NOT NULL,
    reference      text,
    settlement_id  uuid        REFERENCES rail.settlements (id),
    direction      text,
    settled_amount bigint,
    file_amount    bigint,
    line_no        integer,
    note           text,
    created_at     timestamptz NOT NULL,
    CONSTRAINT statement_differences_kind_known CHECK (kind IN ('omitted', 'phantom', 'altered', 'duplicate', 'late')),
    CONSTRAINT statement_differences_applied CHECK ((applied) = (reference IS NOT NULL) AND (applied) = (note IS NULL)),
    CONSTRAINT statement_differences_shape CHECK (NOT applied
        OR (kind = 'phantom' AND settlement_id IS NULL AND settled_amount IS NULL AND file_amount IS NOT NULL)
        OR (kind IN ('omitted', 'late') AND settlement_id IS NOT NULL AND file_amount IS NULL)
        OR (kind IN ('altered', 'duplicate') AND settlement_id IS NOT NULL AND file_amount IS NOT NULL))
);

CREATE INDEX statement_differences_statement_idx ON rail.statement_differences (statement_id, kind);
CREATE UNIQUE INDEX statement_differences_settlement_once ON rail.statement_differences (settlement_id)
    WHERE settlement_id IS NOT NULL;

-- Each participant's mailbox: the files published to it, numbered from 1, read from a cursor. A repeated file (a fault)
-- is two entries of the same file.
CREATE TABLE rail.mailbox (
    participant_id text        NOT NULL REFERENCES rail.participants (id),
    sequence       bigint      NOT NULL,
    statement_id   uuid        NOT NULL REFERENCES rail.statements (id),
    repeated       boolean     NOT NULL DEFAULT false,
    published_at   timestamptz NOT NULL,
    CONSTRAINT mailbox_pkey PRIMARY KEY (participant_id, sequence),
    CONSTRAINT mailbox_sequence_positive CHECK (sequence >= 1)
);

-- The mailbox's fault, switched as the others (off, next, on): a repeated file is published twice.
CREATE TABLE rail.mailbox_faults (
    kind       text        PRIMARY KEY,
    mode       text        NOT NULL DEFAULT 'off',
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT mailbox_faults_kind_known CHECK (kind IN ('repeated_file')),
    CONSTRAINT mailbox_faults_mode_known CHECK (mode IN ('off', 'next', 'on'))
);

INSERT INTO rail.mailbox_faults (kind) VALUES ('repeated_file');

-- Each closed day and what its close did.
CREATE TABLE rail.settlement_closes (
    settlement_date date        PRIMARY KEY,
    next_date       date        NOT NULL,
    closed_at       timestamptz NOT NULL,
    files           integer     NOT NULL,
    lines           integer     NOT NULL,
    differences     integer     NOT NULL,
    repeated        boolean     NOT NULL,
    CONSTRAINT settlement_closes_in_order CHECK (next_date = settlement_date + 1),
    CONSTRAINT settlement_closes_counts CHECK (files >= 0 AND lines >= 0 AND differences >= 0)
);

CREATE TRIGGER settlement_day_keep AFTER UPDATE OR DELETE ON rail.settlement_day
    FOR EACH ROW EXECUTE FUNCTION rail.keep_rows('settlement_date', 'closes', 'updated_at');
CREATE TRIGGER settlements_keep AFTER UPDATE OR DELETE ON rail.settlements
    FOR EACH ROW EXECUTE FUNCTION rail.keep_rows();
CREATE TRIGGER statements_keep AFTER UPDATE OR DELETE ON rail.statements
    FOR EACH ROW EXECUTE FUNCTION rail.keep_rows();
CREATE TRIGGER statement_lines_keep AFTER UPDATE OR DELETE ON rail.statement_lines
    FOR EACH ROW EXECUTE FUNCTION rail.keep_rows();
CREATE TRIGGER statement_differences_keep AFTER UPDATE OR DELETE ON rail.statement_differences
    FOR EACH ROW EXECUTE FUNCTION rail.keep_rows();
CREATE TRIGGER mailbox_keep AFTER UPDATE OR DELETE ON rail.mailbox
    FOR EACH ROW EXECUTE FUNCTION rail.keep_rows();
CREATE TRIGGER mailbox_faults_keep AFTER UPDATE OR DELETE ON rail.mailbox_faults
    FOR EACH ROW EXECUTE FUNCTION rail.keep_rows('mode', 'updated_at');
CREATE TRIGGER settlement_closes_keep AFTER UPDATE OR DELETE ON rail.settlement_closes
    FOR EACH ROW EXECUTE FUNCTION rail.keep_rows();
