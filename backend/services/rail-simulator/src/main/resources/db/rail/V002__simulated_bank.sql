-- Two changes of the simulator (ADR 63, 69).
--
-- 1. A settled transfer may be returned in parts: several returns of one transfer, each settled while what they add up
--    to stays within what the transfer settled; one that would go beyond is rejected (AM02). The whole return of before
--    is a return of the whole amount and works as it did.
--
-- 2. The simulated bank that pays the ledger's payouts, in a schema of its own (bank) of the stack's PostgreSQL, next to
--    the rail's and migrated with the simulator's own history. It is a simulator of this repository: it connects to no
--    bank and no clearing house, every piece of its data is synthetic, and its destination banks are fictitious, as their
--    names say. Its client is the organization, known by the participant it already is in the simulator; it gets an
--    account in COP the first time it needs one. The bank has a business date that moves only when someone closes the
--    day, Monday to Friday (it models no holidays); closing it decides, in order of arrival, the batches received that
--    day, by rules that give the same result for the same data, and publishes each batch's status report in the
--    participant's outbox. Amounts are bigint minor units of COP.

-- 1. Partial returns of the rail.
DROP INDEX rail.returns_once;

CREATE OR REPLACE FUNCTION rail.check_return() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    transfer rail.transfers%ROWTYPE;
    returned bigint;
BEGIN
    IF TG_OP <> 'INSERT' THEN
        RAISE EXCEPTION 'returns are written once and never change' USING ERRCODE = 'restrict_violation';
    END IF;
    IF NEW.status = 'settled' THEN
        -- The transfer's row is locked, so that returns of one transfer settled at once are added up one after another.
        SELECT * INTO transfer FROM rail.transfers WHERE id = NEW.transfer_id FOR UPDATE;
        IF NOT FOUND OR transfer.status <> 'settled' OR transfer.creditor_participant <> NEW.participant_id
                OR transfer.currency <> NEW.currency THEN
            RAISE EXCEPTION 'return % gives back a transfer % that % did not receive settled', NEW.id, NEW.transfer_id,
                NEW.participant_id USING ERRCODE = 'check_violation';
        END IF;
        SELECT coalesce(sum(amount), 0) INTO returned FROM rail.returns
            WHERE transfer_id = NEW.transfer_id AND status = 'settled';
        IF returned > transfer.amount THEN
            RAISE EXCEPTION 'the returns of transfer % add up to %, more than the % it settled', NEW.transfer_id, returned,
                transfer.amount USING ERRCODE = 'check_violation';
        END IF;
    END IF;
    RETURN NULL;
END
$$;

CREATE INDEX returns_transfer_idx ON rail.returns (transfer_id) WHERE status = 'settled';

-- 2. The simulated bank.
CREATE SCHEMA bank;

-- Rows of this schema are never deleted, and only the columns named as trigger arguments may change.
CREATE FUNCTION bank.refuse_changes() RETURNS trigger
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

-- The bank's business date: one row, always a weekday. It starts on the first weekday from today in Colombia, and moves
-- to the next weekday each time the day is closed. Every upload reads it under a shared lock and every close holds it
-- exclusively, so a file arrives either before a close (and is decided by it) or after it (and waits for the next).
CREATE TABLE bank.calendar (
    id            boolean     PRIMARY KEY DEFAULT true,
    business_date date        NOT NULL,
    closes        integer     NOT NULL DEFAULT 0,
    updated_at    timestamptz NOT NULL,
    CONSTRAINT calendar_one_row CHECK (id),
    CONSTRAINT calendar_weekday CHECK (extract(isodow FROM business_date) BETWEEN 1 AND 5)
);

INSERT INTO bank.calendar (business_date, updated_at)
SELECT today + CASE extract(isodow FROM today) WHEN 6 THEN 2 WHEN 7 THEN 1 ELSE 0 END, clock_timestamp()
FROM (SELECT (now() AT TIME ZONE 'America/Bogota')::date AS today) colombia;

-- Each closed day and what its close did.
CREATE TABLE bank.day_closes (
    business_date date        PRIMARY KEY,
    next_date     date        NOT NULL,
    closed_at     timestamptz NOT NULL,
    batches       integer     NOT NULL,
    paid          integer     NOT NULL,
    rejected      integer     NOT NULL,
    returned      integer     NOT NULL,
    published     integer     NOT NULL,
    CONSTRAINT day_closes_in_order CHECK (next_date > business_date),
    CONSTRAINT day_closes_counts CHECK (batches >= 0 AND paid >= 0 AND rejected >= 0 AND returned >= 0 AND published >= 0)
);

-- The banks the simulated bank pays to: fixed and fictitious.
CREATE TABLE bank.destination_banks (
    code text PRIMARY KEY,
    name text NOT NULL,
    CONSTRAINT destination_banks_code_format CHECK (code ~ '^[0-9]{4}$')
);

INSERT INTO bank.destination_banks (code, name) VALUES
    ('9001', 'Banco Simulado Uno'), ('9002', 'Banco Simulado Dos'), ('9003', 'Cooperativa Simulada Tres');

-- The account of each client in COP. Its balance goes up with deposits and with returns, down with each payout paid, and
-- never below zero. last_sequence numbers the files of the client's outbox; it moves with the account's row locked, so
-- the outbox is filled in order and a reader by cursor never skips a file.
CREATE TABLE bank.accounts (
    participant_id text        PRIMARY KEY REFERENCES rail.participants (id),
    account_number text        NOT NULL,
    currency       text        NOT NULL DEFAULT 'COP',
    balance        bigint      NOT NULL DEFAULT 0,
    last_sequence  bigint      NOT NULL DEFAULT 0,
    opened_at      timestamptz NOT NULL,
    updated_at     timestamptz NOT NULL,
    CONSTRAINT accounts_number_unique UNIQUE (account_number),
    CONSTRAINT accounts_number_format CHECK (account_number ~ '^[0-9]{10}$'),
    CONSTRAINT accounts_currency CHECK (currency = 'COP'),
    CONSTRAINT accounts_balance_never_negative CHECK (balance BETWEEN 0 AND 9007199254740991),
    CONSTRAINT accounts_sequence CHECK (last_sequence >= 0)
);

-- Deposits into a client's account, each with a reference of the depositor's that is used once per account.
CREATE TABLE bank.deposits (
    id             uuid        PRIMARY KEY,
    participant_id text        NOT NULL REFERENCES bank.accounts (participant_id),
    reference      text        NOT NULL,
    amount         bigint      NOT NULL,
    business_date  date        NOT NULL,
    deposited_at   timestamptz NOT NULL,
    CONSTRAINT deposits_reference_unique UNIQUE (participant_id, reference),
    CONSTRAINT deposits_reference_length CHECK (char_length(reference) BETWEEN 1 AND 64 AND reference = btrim(reference)),
    CONSTRAINT deposits_amount_range CHECK (amount BETWEEN 1 AND 999999999999999)
);

-- Every file exchanged with a client: the batches it sent (received) and the reports and notices the bank published for
-- it (published), each with its type, its message identifier and the SHA-256 of its bytes, which never change. A batch
-- with the same message is received once. A published file enters the outbox with a sequence number when it is
-- published: at once, at a later close (a late report, publish_on), or only when the client asks about its batch (a
-- lost report, withheld).
CREATE TABLE bank.files (
    id             uuid        PRIMARY KEY,
    participant_id text        NOT NULL REFERENCES bank.accounts (participant_id),
    direction      text        NOT NULL,
    file_type      text        NOT NULL,
    message_id     text        NOT NULL,
    sha256         bytea       NOT NULL,
    content        bytea       NOT NULL,
    business_date  date        NOT NULL,
    created_at     timestamptz NOT NULL,
    batch_id       uuid,
    sequence       bigint,
    published_at   timestamptz,
    publish_on     date,
    withheld       boolean     NOT NULL DEFAULT false,
    faults         text[]      NOT NULL DEFAULT '{}',
    CONSTRAINT files_direction_known CHECK (direction IN ('received', 'published')),
    CONSTRAINT files_type_known CHECK (file_type IN ('pain.001.001.09', 'pain.002.001.10', 'camt.054.001.08')),
    CONSTRAINT files_type_direction CHECK ((direction = 'received') = (file_type = 'pain.001.001.09')),
    CONSTRAINT files_fingerprint CHECK (sha256 = sha256(content)),
    CONSTRAINT files_received_shape CHECK (direction = 'published'
        OR (sequence IS NULL AND published_at IS NULL AND publish_on IS NULL AND NOT withheld)),
    CONSTRAINT files_publication CHECK ((sequence IS NULL) = (published_at IS NULL)),
    CONSTRAINT files_sequence_positive CHECK (sequence >= 1)
);

CREATE UNIQUE INDEX files_received_once ON bank.files (participant_id, message_id) WHERE direction = 'received';
CREATE UNIQUE INDEX files_outbox ON bank.files (participant_id, sequence) WHERE sequence IS NOT NULL;
CREATE INDEX files_batch_idx ON bank.files (batch_id) WHERE batch_id IS NOT NULL;
CREATE INDEX files_created_idx ON bank.files (created_at DESC, id);
-- The close's search for late reports whose day has come.
CREATE INDEX files_late_idx ON bank.files (publish_on) WHERE sequence IS NULL AND publish_on IS NOT NULL;

-- A batch the bank received: decided at the close of the business date it arrived on, in order of arrival.
CREATE TABLE bank.batches (
    id                uuid        PRIMARY KEY,
    participant_id    text        NOT NULL REFERENCES bank.accounts (participant_id),
    file_id           uuid        NOT NULL REFERENCES bank.files (id),
    message_id        text        NOT NULL,
    payment_info_id   text        NOT NULL,
    business_date     date        NOT NULL,
    received_at       timestamptz NOT NULL,
    transaction_count integer     NOT NULL,
    control_sum       bigint      NOT NULL,
    status            text        NOT NULL,
    processed_on      date,
    processed_at      timestamptz,
    CONSTRAINT batches_file_unique UNIQUE (file_id),
    CONSTRAINT batches_message_unique UNIQUE (participant_id, message_id),
    CONSTRAINT batches_status_known CHECK (status IN ('received', 'processed')),
    CONSTRAINT batches_processed CHECK ((status = 'processed') = (processed_on IS NOT NULL AND processed_at IS NOT NULL)
        AND processed_on >= business_date),
    CONSTRAINT batches_counts CHECK (transaction_count >= 1 AND control_sum >= 1)
);

CREATE INDEX batches_pending_idx ON bank.batches (business_date, received_at, id) WHERE status = 'received';

-- A transaction of a batch, decided once at its batch's close: paid (the client's account down by its amount) or
-- rejected with its reason; a paid one may be due to come back at a later close, and then it is returned (the account
-- up again) with its reason.
CREATE TABLE bank.transactions (
    id              uuid    PRIMARY KEY,
    batch_id        uuid    NOT NULL REFERENCES bank.batches (id),
    participant_id  text    NOT NULL,
    position        integer NOT NULL,
    instruction_id  text,
    end_to_end_id   text    NOT NULL,
    amount          bigint  NOT NULL,
    currency        text    NOT NULL,
    creditor_bank   text    NOT NULL,
    account_type    text,
    account_number  text    NOT NULL,
    creditor_name   text    NOT NULL,
    creditor_id     text,
    status          text    NOT NULL,
    reason          text,
    decided_on      date,
    return_due_on   date,
    return_reason   text,
    returned_on     date,
    CONSTRAINT transactions_position_unique UNIQUE (batch_id, position),
    CONSTRAINT transactions_end_to_end_unique UNIQUE (batch_id, end_to_end_id),
    CONSTRAINT transactions_status_known CHECK (status IN ('pending', 'paid', 'rejected', 'returned')),
    CONSTRAINT transactions_reason_known CHECK (reason IN ('AC01', 'AC04', 'AC06', 'AM04', 'RC01', 'MS03')),
    CONSTRAINT transactions_return_reason_known CHECK (return_reason IN ('AC04', 'MS03')),
    CONSTRAINT transactions_amount_range CHECK (amount BETWEEN 1 AND 999999999999999),
    CONSTRAINT transactions_currency CHECK (currency = 'COP'),
    CONSTRAINT transactions_rejected CHECK ((status = 'rejected') = (reason IS NOT NULL)),
    CONSTRAINT transactions_decided CHECK ((status = 'pending') = (decided_on IS NULL)),
    CONSTRAINT transactions_return_due CHECK ((return_due_on IS NULL) = (return_reason IS NULL)
        AND (return_due_on IS NULL OR status IN ('paid', 'returned')) AND return_due_on > decided_on),
    CONSTRAINT transactions_returned CHECK ((status = 'returned') = (returned_on IS NOT NULL)
        AND (status <> 'returned' OR return_due_on IS NOT NULL))
);

CREATE INDEX transactions_returns_due_idx ON bank.transactions (return_due_on) WHERE status = 'paid' AND return_due_on IS NOT NULL;

-- A transaction is decided once and returned once, and nothing else of it changes.
CREATE FUNCTION bank.decide_transaction_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'pending' THEN
            RAISE EXCEPTION 'transaction % arrives %, but every transaction arrives pending', NEW.id, NEW.status
                USING ERRCODE = 'check_violation';
        END IF;
        RETURN NULL;
    END IF;
    IF NOT ((OLD.status = 'pending' AND NEW.status IN ('paid', 'rejected')) OR (OLD.status = 'paid' AND NEW.status = 'returned')) THEN
        RAISE EXCEPTION 'transaction % is % and cannot become %', OLD.id, OLD.status, NEW.status
            USING ERRCODE = 'restrict_violation';
    END IF;
    IF OLD.status = 'paid' AND (NEW.return_due_on IS DISTINCT FROM OLD.return_due_on
            OR NEW.return_reason IS DISTINCT FROM OLD.return_reason OR NEW.decided_on IS DISTINCT FROM OLD.decided_on) THEN
        RAISE EXCEPTION 'transaction % keeps what its decision set', OLD.id USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER transactions_decided_once AFTER INSERT OR UPDATE ON bank.transactions
    FOR EACH ROW EXECUTE FUNCTION bank.decide_transaction_once();
CREATE TRIGGER transactions_keep AFTER UPDATE OR DELETE ON bank.transactions
    FOR EACH ROW EXECUTE FUNCTION bank.refuse_changes('status', 'reason', 'decided_on', 'return_due_on', 'return_reason',
        'returned_on');

-- The bank's faults, switched with one click as the rail's are: off, for the next batch, or until switched off.
--   late_report:      a batch's status report is published one close later;
--   duplicate_report: a batch's status report is published twice, as two files with the same message;
--   lost_report:      a batch's status report is published only when the client asks about the batch;
--   return_paid:      a batch's paid payouts are returned at the next close, with MS03.
CREATE TABLE bank.faults (
    kind       text        PRIMARY KEY,
    mode       text        NOT NULL DEFAULT 'off',
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT faults_kind_known CHECK (kind IN ('late_report', 'duplicate_report', 'lost_report', 'return_paid')),
    CONSTRAINT faults_mode_known CHECK (mode IN ('off', 'next', 'on'))
);

INSERT INTO bank.faults (kind) VALUES ('late_report'), ('duplicate_report'), ('lost_report'), ('return_paid');

-- Deposits, files and batches keep what they recorded; only publication and processing move forward.
CREATE TRIGGER deposits_keep AFTER UPDATE OR DELETE ON bank.deposits
    FOR EACH ROW EXECUTE FUNCTION bank.refuse_changes();
CREATE TRIGGER files_keep AFTER UPDATE OR DELETE ON bank.files
    FOR EACH ROW EXECUTE FUNCTION bank.refuse_changes('sequence', 'published_at', 'withheld');
CREATE TRIGGER batches_keep AFTER UPDATE OR DELETE ON bank.batches
    FOR EACH ROW EXECUTE FUNCTION bank.refuse_changes('status', 'processed_on', 'processed_at');
CREATE TRIGGER accounts_keep AFTER UPDATE OR DELETE ON bank.accounts
    FOR EACH ROW EXECUTE FUNCTION bank.refuse_changes('balance', 'last_sequence', 'updated_at');
CREATE TRIGGER day_closes_keep AFTER UPDATE OR DELETE ON bank.day_closes
    FOR EACH ROW EXECUTE FUNCTION bank.refuse_changes();
