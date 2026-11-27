-- Payouts: money a wallet sends to a bank account, in batches the bank answers when it closes its business day (ADR 59
-- to 64). The bank is a simulator of this repository; this schema keeps what the ledger asked, what the bank answered
-- and what each answer did. The money itself moves only through the ledger's entry point: one entry per step, from the
-- payout. What the database can guarantee, it guarantees: a payout moves forward only, once per step; each step that
-- moves money names exactly one entry of that very step and payout; a payout sits in one batch at most; a batch's file
-- never changes and is what its fingerprint says; a batch adds up to what its payouts add up to; and nothing is deleted.

CREATE SCHEMA payouts;

-- Rows of this schema are never deleted, and only the columns named as trigger arguments may change.
CREATE FUNCTION payouts.refuse_changes() RETURNS trigger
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

CREATE FUNCTION payouts.refuse_truncate() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '%.% is never truncated', TG_TABLE_SCHEMA, TG_TABLE_NAME USING ERRCODE = 'restrict_violation';
END
$$;

-- A bank account a wallet in COP is paid out to: the bank (its code, and its name as the bank's directory gave it when
-- the account was added; empty when the directory did not list the code, and the bank then rejects every payout to it
-- with RC01), the kind of account, its number, and the wallet holder's name and identity document, copied when it is
-- added. It is added and deactivated, never edited or deleted.
CREATE TABLE payouts.destinations (
    id                     uuid        PRIMARY KEY,
    organization_id        uuid        NOT NULL,
    wallet_id              uuid        NOT NULL,
    bank_code              text        NOT NULL,
    bank_name              text,
    account_type           text        NOT NULL,
    account_number         text        NOT NULL,
    holder_name            text        NOT NULL,
    holder_document_type   text        NOT NULL,
    holder_document_number text        NOT NULL,
    status                 text        NOT NULL,
    created_at             timestamptz NOT NULL,
    created_by             uuid        NOT NULL,
    deactivated_at         timestamptz,
    deactivated_by         uuid,
    CONSTRAINT destinations_wallet_fk FOREIGN KEY (organization_id, wallet_id)
        REFERENCES accounts.wallets (organization_id, id),
    CONSTRAINT destinations_bank_code_format CHECK (bank_code ~ '^[0-9]{4}$'),
    CONSTRAINT destinations_bank_name_length CHECK (char_length(bank_name) BETWEEN 1 AND 140),
    CONSTRAINT destinations_account_type_known CHECK (account_type IN ('savings', 'checking')),
    CONSTRAINT destinations_account_number_format CHECK (account_number ~ '^[0-9]{6,20}$'),
    CONSTRAINT destinations_holder_name_length CHECK (char_length(holder_name) BETWEEN 1 AND 120),
    CONSTRAINT destinations_document_type_known CHECK (holder_document_type IN ('cc', 'ce', 'nit', 'pp')),
    CONSTRAINT destinations_document_number_format CHECK (CASE holder_document_type
        WHEN 'cc' THEN holder_document_number ~ '^[1-9][0-9]{2,9}$'
        WHEN 'ce' THEN holder_document_number ~ '^[1-9][0-9]{2,9}$'
        WHEN 'nit' THEN holder_document_number ~ '^[0-9]{5,15}-[0-9]$'
        WHEN 'pp' THEN holder_document_number ~ '^[A-Z0-9]{5,20}$'
        ELSE false END),
    CONSTRAINT destinations_status_known CHECK (status IN ('active', 'inactive')),
    CONSTRAINT destinations_created_at_is_id_time CHECK (created_at = uuid_extract_timestamp(id)),
    CONSTRAINT destinations_deactivated CHECK (
        (status = 'inactive') = (deactivated_at IS NOT NULL AND deactivated_by IS NOT NULL) AND deactivated_at >= created_at),
    -- Target of the payouts' foreign key: a payout goes to a destination of its own wallet.
    CONSTRAINT destinations_payout_key UNIQUE (id, organization_id, wallet_id)
);

-- A wallet has a bank account once among its active destinations.
CREATE UNIQUE INDEX destinations_one_active ON payouts.destinations (wallet_id, bank_code, account_number)
    WHERE status = 'active';
CREATE INDEX destinations_wallet_idx ON payouts.destinations (wallet_id, id);

-- Each organization's batch numbers: the row is locked by each cut, so the cuts of one organization run one at a time
-- and number their batches 1, 2, 3 and on.
CREATE TABLE payouts.batch_counters (
    organization_id uuid        PRIMARY KEY REFERENCES identity.organizations (id),
    last_number     integer     NOT NULL,
    updated_at      timestamptz NOT NULL,
    CONSTRAINT batch_counters_last_number CHECK (last_number >= 0)
);

-- A batch: the payouts one cut took, in order of arrival, and the file built for them once, kept with its SHA-256.
-- Closed when it is cut; sent when the bank acknowledged its file; answered when every payout in it has an answer. Its
-- file, count, control sum and fingerprint never change.
CREATE TABLE payouts.batches (
    id                uuid        PRIMARY KEY,
    organization_id   uuid        NOT NULL REFERENCES identity.organizations (id),
    number            integer     NOT NULL,
    status            text        NOT NULL,
    cutoff            text        NOT NULL,
    closed_by         uuid        NOT NULL,
    closed_at         timestamptz NOT NULL,
    participant_id    text        NOT NULL,
    currency          text        NOT NULL,
    payout_count      integer     NOT NULL,
    control_sum       bigint      NOT NULL,
    message_id        text        NOT NULL,
    file_name         text        NOT NULL,
    file_type         text        NOT NULL,
    file_content      bytea       NOT NULL,
    file_sha256       bytea       NOT NULL,
    send_attempts     integer     NOT NULL DEFAULT 0,
    last_attempt_at   timestamptz,
    last_error        text,
    bank_file_id      text,
    sent_at           timestamptz,
    status_queried_at timestamptz,
    status_queries    integer     NOT NULL DEFAULT 0,
    answered_at       timestamptz,
    CONSTRAINT batches_number_unique UNIQUE (organization_id, number),
    CONSTRAINT batches_message_unique UNIQUE (message_id),
    CONSTRAINT batches_status_known CHECK (status IN ('closed', 'sent', 'answered')),
    CONSTRAINT batches_cutoff_known CHECK (cutoff IN ('scheduled', 'manual')),
    CONSTRAINT batches_number_positive CHECK (number >= 1),
    CONSTRAINT batches_currency CHECK (currency = 'COP'),
    CONSTRAINT batches_count_range CHECK (payout_count BETWEEN 1 AND 10000),
    CONSTRAINT batches_control_sum_range CHECK (control_sum BETWEEN 1 AND 9007199254740991),
    CONSTRAINT batches_participant_format CHECK (participant_id ~ '^[0-9]{6}$'),
    -- The file is what its fingerprint says it is.
    CONSTRAINT batches_file_fingerprint CHECK (file_sha256 = sha256(file_content)),
    CONSTRAINT batches_closed_at_is_id_time CHECK (closed_at = uuid_extract_timestamp(id)),
    CONSTRAINT batches_sent CHECK ((status IN ('sent', 'answered')) = (sent_at IS NOT NULL AND bank_file_id IS NOT NULL)),
    CONSTRAINT batches_answered CHECK ((status = 'answered') = (answered_at IS NOT NULL)),
    CONSTRAINT batches_in_order CHECK (sent_at >= closed_at AND answered_at >= sent_at),
    CONSTRAINT batches_attempts CHECK (send_attempts >= 0 AND status_queries >= 0),
    -- Target of the payouts' foreign key: a payout's batch belongs to its organization.
    CONSTRAINT batches_payout_key UNIQUE (id, organization_id)
);

CREATE INDEX batches_organization_idx ON payouts.batches (organization_id, id);
-- The worker's search for batches to send and for batches the bank has not answered.
CREATE INDEX batches_unsent_idx ON payouts.batches (id) WHERE status = 'closed';
CREATE INDEX batches_unanswered_idx ON payouts.batches (sent_at) WHERE status = 'sent';

-- A payout: an amount in COP from a wallet to one of its destinations. Its money leaves the wallet when it is
-- requested (an entry into 2300) and each later step that moves money is one more entry from the payout:
--   requested -> cancelled (before any batch: back to the wallet, or to 2700 when the wallet no longer takes entries)
--   requested -> batched -> sent (the bank acknowledged the batch's file)
--   sent -> paid (2300 to 1200) or rejected (back to the wallet, or to 2700, with the bank's reason)
--   paid -> returned (the bank returned it after paying: 1200 back to the wallet, or to 2700, with the bank's reason)
-- credited_to says where the money went back to. Each step's entry is named through a composite foreign key on its id,
-- organization, kind and origin, so it can only be an entry of that very step and payout.
CREATE TABLE payouts.payouts (
    id                      uuid        PRIMARY KEY,
    organization_id         uuid        NOT NULL,
    wallet_id               uuid        NOT NULL,
    account_id              uuid        NOT NULL,
    destination_id          uuid        NOT NULL,
    amount                  bigint      NOT NULL,
    currency                text        NOT NULL,
    status                  text        NOT NULL,
    reason                  text,
    credited_to             text,
    request_key             text,
    requested_by            uuid        NOT NULL,
    requested_at            timestamptz NOT NULL,
    batch_id                uuid,
    batch_position          integer,
    batched_at              timestamptz,
    sent_at                 timestamptz,
    paid_at                 timestamptz,
    rejected_at             timestamptz,
    returned_at             timestamptz,
    cancelled_at            timestamptz,
    cancelled_by            uuid,
    -- The bank's files that answered it: the status report that paid or rejected it, and the notice that returned it.
    answer_message_id       text,
    return_message_id       text,
    request_entry_id        uuid        NOT NULL,
    cancellation_entry_id   uuid,
    settlement_entry_id     uuid,
    rejection_entry_id      uuid,
    return_entry_id         uuid,
    request_entry_kind      text        GENERATED ALWAYS AS ('payout_request') STORED,
    cancellation_entry_kind text        GENERATED ALWAYS AS ('payout_cancellation') STORED,
    settlement_entry_kind   text        GENERATED ALWAYS AS ('payout_settlement') STORED,
    rejection_entry_kind    text        GENERATED ALWAYS AS ('payout_rejection') STORED,
    return_entry_kind       text        GENERATED ALWAYS AS ('payout_return') STORED,
    CONSTRAINT payouts_wallet_fk FOREIGN KEY (organization_id, wallet_id)
        REFERENCES accounts.wallets (organization_id, id),
    CONSTRAINT payouts_destination_fk FOREIGN KEY (destination_id, organization_id, wallet_id)
        REFERENCES payouts.destinations (id, organization_id, wallet_id),
    CONSTRAINT payouts_batch_fk FOREIGN KEY (batch_id, organization_id) REFERENCES payouts.batches (id, organization_id),
    -- Each step names an entry of the organization, of that step's kind, that comes from this very payout (V012).
    CONSTRAINT payouts_request_entry_fk FOREIGN KEY (request_entry_id, organization_id, request_entry_kind, id)
        REFERENCES ledger.entries (id, organization_id, kind, origin_id),
    CONSTRAINT payouts_cancellation_entry_fk FOREIGN KEY (cancellation_entry_id, organization_id, cancellation_entry_kind, id)
        REFERENCES ledger.entries (id, organization_id, kind, origin_id),
    CONSTRAINT payouts_settlement_entry_fk FOREIGN KEY (settlement_entry_id, organization_id, settlement_entry_kind, id)
        REFERENCES ledger.entries (id, organization_id, kind, origin_id),
    CONSTRAINT payouts_rejection_entry_fk FOREIGN KEY (rejection_entry_id, organization_id, rejection_entry_kind, id)
        REFERENCES ledger.entries (id, organization_id, kind, origin_id),
    CONSTRAINT payouts_return_entry_fk FOREIGN KEY (return_entry_id, organization_id, return_entry_kind, id)
        REFERENCES ledger.entries (id, organization_id, kind, origin_id),
    CONSTRAINT payouts_status_known CHECK (
        status IN ('requested', 'cancelled', 'batched', 'sent', 'paid', 'rejected', 'returned')),
    CONSTRAINT payouts_amount_range CHECK (amount BETWEEN 1 AND 999999999999999),
    CONSTRAINT payouts_currency CHECK (currency = 'COP'),
    CONSTRAINT payouts_reason_known CHECK (reason IN ('AC01', 'AC04', 'AC06', 'AM04', 'RC01', 'MS03')),
    -- The bank's reason is kept on a rejection and on a return, and only there.
    CONSTRAINT payouts_reason_where_answered CHECK ((status IN ('rejected', 'returned')) = (reason IS NOT NULL)),
    CONSTRAINT payouts_credited_to_known CHECK (credited_to IN ('wallet', 'payouts_to_return')),
    CONSTRAINT payouts_credited_back CHECK ((status IN ('cancelled', 'rejected', 'returned')) = (credited_to IS NOT NULL)),
    CONSTRAINT payouts_requested_at_is_id_time CHECK (requested_at = uuid_extract_timestamp(id)),
    CONSTRAINT payouts_batched CHECK (
        (status IN ('batched', 'sent', 'paid', 'rejected', 'returned')) = (batch_id IS NOT NULL)
        AND (batch_id IS NULL) = (batch_position IS NULL) AND (batch_id IS NULL) = (batched_at IS NULL)),
    CONSTRAINT payouts_sent CHECK ((status IN ('sent', 'paid', 'rejected', 'returned')) = (sent_at IS NOT NULL)),
    CONSTRAINT payouts_paid CHECK ((status IN ('paid', 'returned')) = (paid_at IS NOT NULL)
        AND (status IN ('paid', 'returned')) = (settlement_entry_id IS NOT NULL)),
    CONSTRAINT payouts_rejected CHECK ((status = 'rejected') = (rejected_at IS NOT NULL)
        AND (status = 'rejected') = (rejection_entry_id IS NOT NULL)),
    CONSTRAINT payouts_returned CHECK ((status = 'returned') = (returned_at IS NOT NULL)
        AND (status = 'returned') = (return_entry_id IS NOT NULL) AND (status = 'returned') = (return_message_id IS NOT NULL)),
    CONSTRAINT payouts_cancelled CHECK ((status = 'cancelled') = (cancelled_at IS NOT NULL)
        AND (status = 'cancelled') = (cancelled_by IS NOT NULL) AND (status = 'cancelled') = (cancellation_entry_id IS NOT NULL)),
    CONSTRAINT payouts_answered CHECK ((status IN ('paid', 'rejected', 'returned')) = (answer_message_id IS NOT NULL)),
    CONSTRAINT payouts_in_order CHECK (batched_at >= requested_at AND sent_at >= batched_at AND paid_at >= sent_at
        AND rejected_at >= sent_at AND returned_at >= paid_at AND cancelled_at >= requested_at),
    CONSTRAINT payouts_batch_position_unique UNIQUE (batch_id, batch_position),
    CONSTRAINT payouts_batch_position_range CHECK (batch_position >= 1),
    -- Target of the foreign keys of the bank's answers: a payout of the organization.
    CONSTRAINT payouts_answer_key UNIQUE (id, organization_id)
);

CREATE INDEX payouts_organization_idx ON payouts.payouts (organization_id, id);
CREATE INDEX payouts_status_idx ON payouts.payouts (organization_id, status, id);
CREATE INDEX payouts_wallet_idx ON payouts.payouts (wallet_id, id);
CREATE INDEX payouts_batch_idx ON payouts.payouts (batch_id, batch_position) WHERE batch_id IS NOT NULL;
-- The cut's search: an organization's payouts that wait for a batch, in order of arrival.
CREATE INDEX payouts_requested_idx ON payouts.payouts (organization_id, id) WHERE status = 'requested';

-- A payout is born requested, with the entry that took its money out of the wallet, and moves forward once per step;
-- only the columns of each step change, each set once, and it is never deleted.
CREATE FUNCTION payouts.move_payout_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'requested' THEN
            RAISE EXCEPTION 'payout % is asked for as %, but every payout is born requested', NEW.id, NEW.status
                USING ERRCODE = 'check_violation';
        END IF;
        RETURN NULL;
    END IF;
    IF OLD.status IS DISTINCT FROM NEW.status AND NOT (
            (OLD.status = 'requested' AND NEW.status IN ('cancelled', 'batched'))
            OR (OLD.status = 'batched' AND NEW.status = 'sent')
            OR (OLD.status = 'sent' AND NEW.status IN ('paid', 'rejected'))
            OR (OLD.status = 'paid' AND NEW.status = 'returned')) THEN
        RAISE EXCEPTION 'payout % is % and cannot become %', OLD.id, OLD.status, NEW.status
            USING ERRCODE = 'restrict_violation';
    END IF;
    IF (OLD.batch_id IS NOT NULL AND NEW.batch_id IS DISTINCT FROM OLD.batch_id)
            OR (OLD.batch_position IS NOT NULL AND NEW.batch_position IS DISTINCT FROM OLD.batch_position)
            OR (OLD.batched_at IS NOT NULL AND NEW.batched_at IS DISTINCT FROM OLD.batched_at)
            OR (OLD.sent_at IS NOT NULL AND NEW.sent_at IS DISTINCT FROM OLD.sent_at)
            OR (OLD.paid_at IS NOT NULL AND NEW.paid_at IS DISTINCT FROM OLD.paid_at)
            OR (OLD.settlement_entry_id IS NOT NULL AND NEW.settlement_entry_id IS DISTINCT FROM OLD.settlement_entry_id)
            OR (OLD.answer_message_id IS NOT NULL AND NEW.answer_message_id IS DISTINCT FROM OLD.answer_message_id)
            OR (OLD.reason IS NOT NULL AND NEW.reason IS DISTINCT FROM OLD.reason)
            OR (OLD.credited_to IS NOT NULL AND NEW.credited_to IS DISTINCT FROM OLD.credited_to) THEN
        RAISE EXCEPTION 'payout % keeps what each of its steps set', OLD.id USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER payouts_move_once AFTER INSERT OR UPDATE ON payouts.payouts
    FOR EACH ROW EXECUTE FUNCTION payouts.move_payout_once();
CREATE TRIGGER payouts_keep AFTER UPDATE OR DELETE ON payouts.payouts
    FOR EACH ROW EXECUTE FUNCTION payouts.refuse_changes('status', 'reason', 'credited_to', 'batch_id', 'batch_position',
        'batched_at', 'sent_at', 'paid_at', 'rejected_at', 'returned_at', 'cancelled_at', 'cancelled_by',
        'answer_message_id', 'return_message_id', 'cancellation_entry_id', 'settlement_entry_id', 'rejection_entry_id',
        'return_entry_id');

-- A batch is born closed and moves forward once: closed to sent, sent to answered. Its file and figures never change.
CREATE FUNCTION payouts.move_batch_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'closed' THEN
            RAISE EXCEPTION 'batch % is born %, but every batch is born closed', NEW.id, NEW.status
                USING ERRCODE = 'check_violation';
        END IF;
        RETURN NULL;
    END IF;
    IF OLD.status IS DISTINCT FROM NEW.status AND NOT (
            (OLD.status = 'closed' AND NEW.status = 'sent') OR (OLD.status = 'sent' AND NEW.status = 'answered')) THEN
        RAISE EXCEPTION 'batch % is % and cannot become %', OLD.id, OLD.status, NEW.status
            USING ERRCODE = 'restrict_violation';
    END IF;
    IF (OLD.sent_at IS NOT NULL AND NEW.sent_at IS DISTINCT FROM OLD.sent_at)
            OR (OLD.bank_file_id IS NOT NULL AND NEW.bank_file_id IS DISTINCT FROM OLD.bank_file_id) THEN
        RAISE EXCEPTION 'batch % keeps what each of its steps set', OLD.id USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER batches_move_once AFTER INSERT OR UPDATE ON payouts.batches
    FOR EACH ROW EXECUTE FUNCTION payouts.move_batch_once();
CREATE TRIGGER batches_keep AFTER UPDATE OR DELETE ON payouts.batches
    FOR EACH ROW EXECUTE FUNCTION payouts.refuse_changes('status', 'send_attempts', 'last_attempt_at', 'last_error',
        'bank_file_id', 'sent_at', 'status_queried_at', 'status_queries', 'answered_at');

-- When the transaction that cut a batch commits, the batch counts and adds up exactly the payouts it took, which sit in
-- it at positions 1 to its count.
CREATE FUNCTION payouts.check_batch() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    found_payouts integer;
    found_sum     bigint;
    last_position integer;
BEGIN
    SELECT count(*), coalesce(sum(amount), 0), coalesce(max(batch_position), 0)
        INTO found_payouts, found_sum, last_position
        FROM payouts.payouts WHERE batch_id = NEW.id;
    IF found_payouts <> NEW.payout_count OR found_sum <> NEW.control_sum OR last_position <> NEW.payout_count THEN
        RAISE EXCEPTION 'batch % declares % payouts adding up to %, but holds % adding up to %', NEW.id, NEW.payout_count,
            NEW.control_sum, found_payouts, found_sum USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE CONSTRAINT TRIGGER batches_checked AFTER INSERT ON payouts.batches
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION payouts.check_batch();

-- A destination is deactivated once; nothing else of it changes.
CREATE FUNCTION payouts.deactivate_destination_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status <> 'active' OR NEW.status <> 'inactive' THEN
        RAISE EXCEPTION 'destination % is % and cannot become %', OLD.id, OLD.status, NEW.status
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER destinations_deactivated_once AFTER UPDATE ON payouts.destinations
    FOR EACH ROW EXECUTE FUNCTION payouts.deactivate_destination_once();
CREATE TRIGGER destinations_keep AFTER UPDATE OR DELETE ON payouts.destinations
    FOR EACH ROW EXECUTE FUNCTION payouts.refuse_changes('status', 'deactivated_at', 'deactivated_by');

-- Where the worker reads each organization's outbox at the bank from: the last file it took.
CREATE TABLE payouts.bank_cursors (
    organization_id uuid        PRIMARY KEY REFERENCES identity.organizations (id),
    participant_id  text        NOT NULL,
    last_sequence   bigint      NOT NULL DEFAULT 0,
    polled_at       timestamptz,
    updated_at      timestamptz NOT NULL,
    CONSTRAINT bank_cursors_last_sequence CHECK (last_sequence >= 0)
);

-- Every file the bank published for an organization, as the worker took it from the bank's outbox: kept whole before
-- anything is applied, so that taking it and applying it are two steps and a crash between them loses nothing. A file
-- is applied once; a copy of a message already applied (the bank published it twice) is recorded as repeated and has
-- no effect.
CREATE TABLE payouts.bank_files (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL REFERENCES identity.organizations (id),
    bank_file_id    text        NOT NULL,
    sequence        bigint      NOT NULL,
    file_type       text        NOT NULL,
    message_id      text        NOT NULL,
    sha256          bytea       NOT NULL,
    content         bytea       NOT NULL,
    received_at     timestamptz NOT NULL,
    status          text        NOT NULL,
    applied_at      timestamptz,
    CONSTRAINT bank_files_bank_id_unique UNIQUE (organization_id, bank_file_id),
    CONSTRAINT bank_files_sequence_unique UNIQUE (organization_id, sequence),
    CONSTRAINT bank_files_type_known CHECK (file_type IN ('pain.002.001.10', 'camt.054.001.08')),
    CONSTRAINT bank_files_status_known CHECK (status IN ('received', 'applied', 'repeated', 'unreadable')),
    CONSTRAINT bank_files_fingerprint CHECK (sha256 = sha256(content)),
    CONSTRAINT bank_files_applied CHECK ((status = 'received') = (applied_at IS NULL)),
    CONSTRAINT bank_files_received_at_is_id_time CHECK (received_at = uuid_extract_timestamp(id))
);

-- One applied file per message of the bank.
CREATE UNIQUE INDEX bank_files_one_applied ON payouts.bank_files (organization_id, message_id) WHERE status = 'applied';
CREATE INDEX bank_files_pending_idx ON payouts.bank_files (organization_id, sequence) WHERE status = 'received';

-- What each transaction of a received file did, recorded in the transaction that applied it: applied (it moved the
-- payout a step), repeated (the payout had that answer already), contradictory (it contradicts how the payout ended),
-- unknown (no payout of the organization has that identifier) or waiting (a return of a payout not paid yet: it is
-- applied when the payout is paid). A transaction is recorded once, so a file applied again does nothing twice.
CREATE TABLE payouts.bank_answers (
    file_id       uuid        NOT NULL REFERENCES payouts.bank_files (id),
    position      integer     NOT NULL,
    end_to_end_id text        NOT NULL,
    payout_id     uuid,
    answer        text        NOT NULL,
    reason        text,
    outcome       text        NOT NULL,
    recorded_at   timestamptz NOT NULL,
    CONSTRAINT bank_answers_pkey PRIMARY KEY (file_id, position),
    CONSTRAINT bank_answers_answer_known CHECK (answer IN ('paid', 'rejected', 'returned')),
    CONSTRAINT bank_answers_reason_known CHECK (reason IN ('AC01', 'AC04', 'AC06', 'AM04', 'RC01', 'MS03')),
    CONSTRAINT bank_answers_outcome_known CHECK (outcome IN ('applied', 'repeated', 'contradictory', 'unknown', 'waiting')),
    CONSTRAINT bank_answers_payout CHECK ((outcome = 'unknown') = (payout_id IS NULL)),
    CONSTRAINT bank_answers_position_range CHECK (position >= 1)
);

CREATE INDEX bank_answers_payout_idx ON payouts.bank_answers (payout_id) WHERE payout_id IS NOT NULL;

-- A return the bank sent for a payout that the ledger does not see paid yet (its report was lost or is late). It waits
-- here, and the transaction that records the payment applies it. A payout has one waiting return at most.
CREATE TABLE payouts.waiting_returns (
    payout_id       uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    file_id         uuid        NOT NULL REFERENCES payouts.bank_files (id),
    message_id      text        NOT NULL,
    reason          text        NOT NULL,
    received_at     timestamptz NOT NULL,
    applied_at      timestamptz,
    CONSTRAINT waiting_returns_payout_fk FOREIGN KEY (payout_id, organization_id)
        REFERENCES payouts.payouts (id, organization_id),
    CONSTRAINT waiting_returns_reason_known CHECK (reason IN ('AC01', 'AC04', 'AC06', 'AM04', 'RC01', 'MS03')),
    CONSTRAINT waiting_returns_applied CHECK (applied_at >= received_at)
);

CREATE INDEX waiting_returns_waiting_idx ON payouts.waiting_returns (received_at) WHERE applied_at IS NULL;

-- Counters, cursors and files change only where they record progress; answers never change.
CREATE TRIGGER batch_counters_keep AFTER UPDATE OR DELETE ON payouts.batch_counters
    FOR EACH ROW EXECUTE FUNCTION payouts.refuse_changes('last_number', 'updated_at');
CREATE TRIGGER bank_cursors_keep AFTER UPDATE OR DELETE ON payouts.bank_cursors
    FOR EACH ROW EXECUTE FUNCTION payouts.refuse_changes('last_sequence', 'polled_at', 'updated_at');
CREATE TRIGGER bank_files_keep AFTER UPDATE OR DELETE ON payouts.bank_files
    FOR EACH ROW EXECUTE FUNCTION payouts.refuse_changes('status', 'applied_at');
CREATE TRIGGER bank_answers_keep AFTER UPDATE OR DELETE ON payouts.bank_answers
    FOR EACH ROW EXECUTE FUNCTION payouts.refuse_changes();
CREATE TRIGGER waiting_returns_keep AFTER UPDATE OR DELETE ON payouts.waiting_returns
    FOR EACH ROW EXECUTE FUNCTION payouts.refuse_changes('applied_at');

CREATE TRIGGER destinations_no_truncate BEFORE TRUNCATE ON payouts.destinations
    FOR EACH STATEMENT EXECUTE FUNCTION payouts.refuse_truncate();
CREATE TRIGGER batch_counters_no_truncate BEFORE TRUNCATE ON payouts.batch_counters
    FOR EACH STATEMENT EXECUTE FUNCTION payouts.refuse_truncate();
CREATE TRIGGER batches_no_truncate BEFORE TRUNCATE ON payouts.batches
    FOR EACH STATEMENT EXECUTE FUNCTION payouts.refuse_truncate();
CREATE TRIGGER payouts_no_truncate BEFORE TRUNCATE ON payouts.payouts
    FOR EACH STATEMENT EXECUTE FUNCTION payouts.refuse_truncate();
CREATE TRIGGER bank_cursors_no_truncate BEFORE TRUNCATE ON payouts.bank_cursors
    FOR EACH STATEMENT EXECUTE FUNCTION payouts.refuse_truncate();
CREATE TRIGGER bank_files_no_truncate BEFORE TRUNCATE ON payouts.bank_files
    FOR EACH STATEMENT EXECUTE FUNCTION payouts.refuse_truncate();
CREATE TRIGGER bank_answers_no_truncate BEFORE TRUNCATE ON payouts.bank_answers
    FOR EACH STATEMENT EXECUTE FUNCTION payouts.refuse_truncate();
CREATE TRIGGER waiting_returns_no_truncate BEFORE TRUNCATE ON payouts.waiting_returns
    FOR EACH STATEMENT EXECUTE FUNCTION payouts.refuse_truncate();
