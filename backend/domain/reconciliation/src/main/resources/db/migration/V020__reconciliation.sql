-- Reconciliation of each organization's rail clearing account (1100) against the rail's settlement files (ADR 88 to
-- 99). The account is reconciled, not a table of operations: every line of 1100 is explained by a line of a file, by
-- an approved adjustment or by its reversal, and every line of a file by a line of 1100 or by an adjustment.
--
-- What the database can guarantee, it guarantees: a file is kept once and applied once; its lines and the ledger's lines
-- are written once and never change; a line of a file and a line of the ledger each belong to one element at most, so
-- neither is matched twice; an element has one open difference at most; differences and every change of them stay; a
-- resolution is proposed by one member and approved or rejected by another, never the same one; and an approved
-- resolution has exactly one adjusting entry, of its organization and from that very resolution.

CREATE SCHEMA reconciliation;

-- Rows of this schema are never deleted, and only the columns named as trigger arguments may change.
CREATE FUNCTION reconciliation.keep_rows() RETURNS trigger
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

CREATE FUNCTION reconciliation.refuse_truncate() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '%.% is never truncated', TG_TABLE_SCHEMA, TG_TABLE_NAME USING ERRCODE = 'restrict_violation';
END
$$;

-- Each organization enrolled in the rail, as reconciliation knows it: its participant, its rail clearing account and
-- its cursor in the rail's mailbox. Every transaction that changes the organization's files, elements, differences or
-- resolutions locks this row first (ADR 99).
CREATE TABLE reconciliation.participants (
    organization_id  uuid        PRIMARY KEY REFERENCES identity.organizations (id),
    participant_id   text        NOT NULL,
    clearing_account uuid        NOT NULL,
    last_sequence    bigint      NOT NULL DEFAULT 0,
    polled_at        timestamptz,
    created_at       timestamptz NOT NULL,
    updated_at       timestamptz NOT NULL,
    CONSTRAINT participants_participant_unique UNIQUE (participant_id),
    CONSTRAINT participants_participant_format CHECK (participant_id ~ '^[0-9]{6}$'),
    CONSTRAINT participants_last_sequence CHECK (last_sequence >= 0)
);

-- Each settlement file taken from the mailbox: kept once, whole, with its SHA-256, and what it says. A file that does
-- not add up, is not the organization's or is not in COP is kept rejected with the reason and never applied; one that
-- arrives before the one it follows waits for it; a valid one is validated, and reconciled once (ADR 90, 93).
CREATE TABLE reconciliation.files (
    id               uuid        PRIMARY KEY,
    organization_id  uuid        NOT NULL REFERENCES reconciliation.participants (organization_id),
    rail_file_id     text        NOT NULL,
    message_id       text        NOT NULL,
    sequence         integer,
    settlement_date  date,
    period_from      timestamptz,
    period_to        timestamptz,
    currency         text,
    opening_balance  bigint,
    closing_balance  bigint,
    line_count       integer,
    credit_count     integer,
    credit_sum       bigint,
    debit_count      integer,
    debit_sum        bigint,
    sha256           bytea       NOT NULL,
    content          bytea       NOT NULL,
    received_at      timestamptz NOT NULL,
    status           text        NOT NULL,
    rejection_reason text,
    validated_at     timestamptz,
    reconciled_at    timestamptz,
    -- The photo its reconciliation took (ADR 96): the clearing account's balance, what was in transit, the open
    -- differences, what nothing explains (always zero), the lines matched and the differences opened, by type.
    ledger_balance   bigint,
    in_transit       bigint,
    open_amount      bigint,
    unexplained      bigint,
    matched_lines    integer,
    differences      jsonb,
    CONSTRAINT files_message_unique UNIQUE (organization_id, message_id),
    CONSTRAINT files_status_known CHECK (status IN ('waiting_previous', 'validated', 'rejected', 'reconciled')),
    CONSTRAINT files_rejection CHECK ((status = 'rejected') = (rejection_reason IS NOT NULL)),
    CONSTRAINT files_fingerprint CHECK (sha256 = sha256(content)),
    CONSTRAINT files_readable CHECK (status = 'rejected' OR (sequence >= 1 AND settlement_date IS NOT NULL
        AND period_to > period_from AND currency = 'COP' AND line_count = credit_count + debit_count
        AND closing_balance = opening_balance + credit_sum - debit_sum)),
    CONSTRAINT files_validated CHECK ((status IN ('validated', 'reconciled')) = (validated_at IS NOT NULL)),
    CONSTRAINT files_reconciled CHECK ((status = 'reconciled') = (reconciled_at IS NOT NULL AND ledger_balance IS NOT NULL
        AND in_transit IS NOT NULL AND open_amount IS NOT NULL AND unexplained IS NOT NULL AND matched_lines IS NOT NULL
        AND differences IS NOT NULL)),
    CONSTRAINT files_received_at_is_id_time CHECK (received_at = uuid_extract_timestamp(id))
);

-- One file of each number at most, rejected ones apart.
CREATE UNIQUE INDEX files_sequence_once ON reconciliation.files (organization_id, sequence) WHERE status <> 'rejected';
CREATE INDEX files_organization_idx ON reconciliation.files (organization_id, received_at DESC, id);
CREATE INDEX files_waiting_idx ON reconciliation.files (organization_id, sequence) WHERE status IN ('waiting_previous', 'validated');

-- A file moves forward once: waiting for the one before, then validated or rejected; validated, then reconciled.
CREATE FUNCTION reconciliation.move_file_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status <> NEW.status AND NOT (
            (OLD.status = 'waiting_previous' AND NEW.status IN ('validated', 'rejected'))
            OR (OLD.status = 'validated' AND NEW.status = 'reconciled')) THEN
        RAISE EXCEPTION 'file % is % and cannot become %', OLD.id, OLD.status, NEW.status USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER files_move_once AFTER UPDATE ON reconciliation.files
    FOR EACH ROW EXECUTE FUNCTION reconciliation.move_file_once();

-- Every entry taken from the mailbox, once, with what it was: a file stored, a repetition (the same message with the
-- same content, which changes nothing) or a conflict (the same message, or the same number, with other content).
CREATE TABLE reconciliation.receipts (
    id               uuid        PRIMARY KEY,
    organization_id  uuid        NOT NULL REFERENCES reconciliation.participants (organization_id),
    mailbox_sequence bigint      NOT NULL,
    rail_file_id     text        NOT NULL,
    message_id       text        NOT NULL,
    sha256           bytea       NOT NULL,
    outcome          text        NOT NULL,
    file_id          uuid        REFERENCES reconciliation.files (id),
    detail           text,
    received_at      timestamptz NOT NULL,
    CONSTRAINT receipts_sequence_unique UNIQUE (organization_id, mailbox_sequence),
    CONSTRAINT receipts_outcome_known CHECK (outcome IN ('stored', 'repeated', 'conflict')),
    CONSTRAINT receipts_file CHECK ((outcome IN ('stored', 'repeated')) = (file_id IS NOT NULL))
);

-- The lines of each file, written once with it. The reference is what both sides know an operation by: a transfer's
-- transaction identifier at the rail, or the identifier the organization gave a return before the rail.
CREATE TABLE reconciliation.file_lines (
    file_id                 uuid        NOT NULL REFERENCES reconciliation.files (id),
    line_no                 integer     NOT NULL,
    organization_id         uuid        NOT NULL,
    direction               text        NOT NULL,
    amount                  bigint      NOT NULL,
    kind                    text        NOT NULL,
    reference               text        NOT NULL,
    end_to_end_id           text,
    original_transaction_id text,
    settlement_date         date        NOT NULL,
    booked_at               timestamptz NOT NULL,
    CONSTRAINT file_lines_pkey PRIMARY KEY (file_id, line_no),
    CONSTRAINT file_lines_number CHECK (line_no >= 1),
    CONSTRAINT file_lines_direction_known CHECK (direction IN ('credit', 'debit')),
    CONSTRAINT file_lines_kind_known CHECK (kind IN ('transfer', 'return')),
    CONSTRAINT file_lines_amount_range CHECK (amount BETWEEN 1 AND 999999999999999)
);

-- The ledger's side: each line of a rail clearing account as the consumer read it from the movements topic, once
-- (ADR 91). Derived from the events, like the movements projection: no foreign key to the ledger's tables. Its reference
-- is the rail's reference of the operation its entry comes from, or none (a manual entry, a reversal).
CREATE TABLE reconciliation.ledger_lines (
    entry_id          uuid        NOT NULL,
    line_no           smallint    NOT NULL,
    organization_id   uuid        NOT NULL,
    account_id        uuid        NOT NULL,
    side              text        NOT NULL,
    amount            bigint      NOT NULL,
    recorded_at       timestamptz NOT NULL,
    entry_kind        text        NOT NULL,
    origin_type       text,
    origin_id         uuid,
    reverses_entry_id uuid,
    reference         text,
    event_id          uuid        NOT NULL,
    stored_at         timestamptz NOT NULL,
    CONSTRAINT ledger_lines_pkey PRIMARY KEY (entry_id, line_no),
    CONSTRAINT ledger_lines_side_known CHECK (side IN ('debit', 'credit')),
    CONSTRAINT ledger_lines_amount_range CHECK (amount BETWEEN 1 AND 999999999999999),
    CONSTRAINT ledger_lines_origin_complete CHECK ((origin_type IS NULL) = (origin_id IS NULL))
);

CREATE INDEX ledger_lines_recorded_idx ON reconciliation.ledger_lines (organization_id, recorded_at, entry_id, line_no);
CREATE INDEX ledger_lines_reference_idx ON reconciliation.ledger_lines (organization_id, reference, side)
    WHERE reference IS NOT NULL;
CREATE INDEX ledger_lines_reverses_idx ON reconciliation.ledger_lines (reverses_entry_id) WHERE reverses_entry_id IS NOT NULL;

-- Elements: what reconciliation explains (ADR 92). Each line of a reconciled file and each line of the ledger that is
-- due belongs to one element, once: an operation by its reference and direction (ref:<credit|debit>:<reference>), a
-- line a file repeats (dup:<file>:<line>), or a line of the ledger without a reference, with its reversal
-- (line:<entry>:<line>). An element has one first line of a file at most; every other line of a file with its
-- reference and direction is a duplicate.
CREATE TABLE reconciliation.element_file_lines (
    file_id         uuid        NOT NULL,
    line_no         integer     NOT NULL,
    organization_id uuid        NOT NULL,
    element         text        NOT NULL,
    role            text        NOT NULL,
    attached_at     timestamptz NOT NULL,
    CONSTRAINT element_file_lines_pkey PRIMARY KEY (file_id, line_no),
    CONSTRAINT element_file_lines_line_fk FOREIGN KEY (file_id, line_no) REFERENCES reconciliation.file_lines (file_id, line_no),
    CONSTRAINT element_file_lines_role_known CHECK (role IN ('primary', 'duplicate')),
    CONSTRAINT element_file_lines_element_format CHECK (element ~ '^(ref:(credit|debit):.+|dup:[0-9a-f-]{36}:[0-9]+)$'),
    CONSTRAINT element_file_lines_role_element CHECK ((role = 'duplicate') = (element LIKE 'dup:%'))
);

CREATE UNIQUE INDEX element_file_lines_one_primary ON reconciliation.element_file_lines (organization_id, element)
    WHERE role = 'primary';
CREATE INDEX element_file_lines_element_idx ON reconciliation.element_file_lines (organization_id, element);

CREATE TABLE reconciliation.element_lines (
    entry_id        uuid        NOT NULL,
    line_no         smallint    NOT NULL,
    organization_id uuid        NOT NULL,
    element         text        NOT NULL,
    attached_at     timestamptz NOT NULL,
    CONSTRAINT element_lines_pkey PRIMARY KEY (entry_id, line_no),
    CONSTRAINT element_lines_line_fk FOREIGN KEY (entry_id, line_no) REFERENCES reconciliation.ledger_lines (entry_id, line_no),
    CONSTRAINT element_lines_element_format CHECK (element ~ '^(ref:(credit|debit):.+|line:[0-9a-f-]{36}:[0-9]+)$')
);

CREATE INDEX element_lines_element_idx ON reconciliation.element_lines (organization_id, element);

-- Differences (ADR 93): what an element lacks for the file and the ledger to say the same of it, with its type and its
-- amount (what the file says minus what the ledger says, as an effect on the organization's position at the rail;
-- positive when the rail says there is more). An element has one open difference at most. A difference closes once:
-- by an approved adjustment, or on its own when what it lacked arrived late or its line was reversed.
CREATE TABLE reconciliation.differences (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL REFERENCES reconciliation.participants (organization_id),
    element         text        NOT NULL,
    type            text        NOT NULL,
    amount          bigint      NOT NULL,
    reference       text,
    file_id         uuid        NOT NULL REFERENCES reconciliation.files (id),
    line_file_id    uuid,
    line_no         integer,
    cause           text,
    undoes_id       uuid        REFERENCES reconciliation.differences (id),
    due_at          timestamptz NOT NULL,
    opened_at       timestamptz NOT NULL,
    status          text        NOT NULL,
    closed_at       timestamptz,
    closed_how      text,
    late_by_ms      bigint,
    CONSTRAINT differences_line_fk FOREIGN KEY (line_file_id, line_no) REFERENCES reconciliation.file_lines (file_id, line_no),
    CONSTRAINT differences_type_known CHECK (type IN ('missing_in_ledger', 'missing_in_rail', 'amount_mismatch', 'duplicate',
        'late')),
    CONSTRAINT differences_amount_range CHECK (amount <> 0 AND amount BETWEEN -999999999999999 AND 999999999999999),
    CONSTRAINT differences_cause_known CHECK (cause IN ('rail', 'ledger', 'reversal')),
    CONSTRAINT differences_late_cause CHECK ((type = 'late') = (cause IS NOT NULL)),
    CONSTRAINT differences_undo CHECK (undoes_id IS NULL OR type = 'late'),
    CONSTRAINT differences_status_known CHECK (status IN ('open', 'closed')),
    CONSTRAINT differences_closed CHECK ((status = 'closed') = (closed_at IS NOT NULL AND closed_how IS NOT NULL)),
    CONSTRAINT differences_closed_how_known CHECK (closed_how IN ('adjusted', 'late', 'reversed')),
    CONSTRAINT differences_late_by CHECK ((closed_how IN ('late', 'reversed')) = (late_by_ms IS NOT NULL) AND late_by_ms >= 0),
    CONSTRAINT differences_in_order CHECK (closed_at >= opened_at),
    CONSTRAINT differences_opened_at_is_id_time CHECK (opened_at = uuid_extract_timestamp(id))
);

-- No two open differences of the same element.
CREATE UNIQUE INDEX differences_one_open ON reconciliation.differences (organization_id, element) WHERE status = 'open';
CREATE INDEX differences_organization_idx ON reconciliation.differences (organization_id, id);
CREATE INDEX differences_element_idx ON reconciliation.differences (organization_id, element, id);
CREATE INDEX differences_file_idx ON reconciliation.differences (file_id, id);

-- A difference is born open and closes once, with nothing but its closing.
CREATE FUNCTION reconciliation.close_difference_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'open' THEN
            RAISE EXCEPTION 'difference % is born %, but every difference is born open', NEW.id, NEW.status
                USING ERRCODE = 'restrict_violation';
        END IF;
        RETURN NULL;
    END IF;
    IF OLD.status <> 'open' OR NEW.status <> 'closed' THEN
        RAISE EXCEPTION 'difference % is % and cannot become %', OLD.id, OLD.status, NEW.status
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER differences_close_once AFTER INSERT OR UPDATE ON reconciliation.differences
    FOR EACH ROW EXECUTE FUNCTION reconciliation.close_difference_once();

-- The ledger's lines that formed each difference when it opened.
CREATE TABLE reconciliation.difference_ledger_lines (
    difference_id uuid     NOT NULL REFERENCES reconciliation.differences (id),
    entry_id      uuid     NOT NULL,
    line_no       smallint NOT NULL,
    CONSTRAINT difference_ledger_lines_pkey PRIMARY KEY (difference_id, entry_id, line_no),
    CONSTRAINT difference_ledger_lines_line_fk FOREIGN KEY (entry_id, line_no)
        REFERENCES reconciliation.ledger_lines (entry_id, line_no)
);

-- Resolutions (ADR 94, 95): the adjusting entry of a difference, proposed by one member and approved or rejected by
-- another, never the same; withdrawn only by whoever proposed it; cancelled by the system when the difference closed on
-- its own. The entry's accounts and amount are fixed by the difference. One pending resolution per difference at most,
-- and one approved, with its one entry.
CREATE TABLE reconciliation.resolutions (
    id                uuid        PRIMARY KEY,
    organization_id   uuid        NOT NULL REFERENCES reconciliation.participants (organization_id),
    difference_id     uuid        NOT NULL REFERENCES reconciliation.differences (id),
    status            text        NOT NULL,
    effect            bigint      NOT NULL,
    amount            bigint      NOT NULL,
    debit_account     uuid        NOT NULL,
    credit_account    uuid        NOT NULL,
    proposed_by       uuid        NOT NULL,
    proposed_at       timestamptz NOT NULL,
    proposal_note     text        NOT NULL,
    decided_by        uuid,
    decided_at        timestamptz,
    decision_note     text,
    cancel_reason     text,
    entry_id          uuid,
    entry_recorded_at timestamptz,
    entry_origin_type text        GENERATED ALWAYS AS ('reconciliation_resolution') STORED,
    CONSTRAINT resolutions_status_known CHECK (status IN ('pending', 'approved', 'rejected', 'withdrawn', 'cancelled')),
    CONSTRAINT resolutions_amount CHECK (amount BETWEEN 1 AND 999999999999999 AND abs(effect) = amount),
    CONSTRAINT resolutions_accounts CHECK (debit_account <> credit_account),
    CONSTRAINT resolutions_proposal_note CHECK (char_length(proposal_note) BETWEEN 1 AND 500
        AND proposal_note = btrim(proposal_note)),
    CONSTRAINT resolutions_decision_note CHECK (decision_note IS NULL OR (char_length(decision_note) BETWEEN 1 AND 500
        AND decision_note = btrim(decision_note))),
    CONSTRAINT resolutions_decided CHECK ((status = 'pending') = (decided_at IS NULL AND decided_by IS NULL)),
    -- Two people: whoever approves or rejects is not whoever proposed.
    CONSTRAINT resolutions_two_people CHECK (status NOT IN ('approved', 'rejected') OR decided_by <> proposed_by),
    CONSTRAINT resolutions_rejection_note CHECK (status <> 'rejected' OR decision_note IS NOT NULL),
    CONSTRAINT resolutions_withdrawn_by_proposer CHECK (status <> 'withdrawn' OR decided_by = proposed_by),
    CONSTRAINT resolutions_cancelled_by_system CHECK ((status = 'cancelled') = (cancel_reason IS NOT NULL)
        AND (status <> 'cancelled' OR decided_by = '00000000-0000-0000-0000-000000000000')),
    CONSTRAINT resolutions_cancel_reason_known CHECK (cancel_reason IN ('late', 'reversed')),
    CONSTRAINT resolutions_entry CHECK ((status = 'approved') = (entry_id IS NOT NULL AND entry_recorded_at IS NOT NULL)),
    CONSTRAINT resolutions_entry_unique UNIQUE (entry_id),
    -- The entry exists, belongs to the organization and comes from this very resolution (V019).
    CONSTRAINT resolutions_entry_fk FOREIGN KEY (entry_id, organization_id, entry_origin_type, id)
        REFERENCES ledger.entries (id, organization_id, origin_type, origin_id),
    CONSTRAINT resolutions_in_order CHECK (decided_at >= proposed_at),
    CONSTRAINT resolutions_proposed_at_is_id_time CHECK (proposed_at = uuid_extract_timestamp(id))
);

CREATE UNIQUE INDEX resolutions_one_pending ON reconciliation.resolutions (difference_id) WHERE status = 'pending';
CREATE UNIQUE INDEX resolutions_one_approved ON reconciliation.resolutions (difference_id) WHERE status = 'approved';
CREATE INDEX resolutions_difference_idx ON reconciliation.resolutions (difference_id, id);

-- A resolution is born pending and is decided once, with nothing but its decision.
CREATE FUNCTION reconciliation.decide_resolution_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'pending' THEN
            RAISE EXCEPTION 'resolution % is born %, but every resolution is born pending', NEW.id, NEW.status
                USING ERRCODE = 'restrict_violation';
        END IF;
        RETURN NULL;
    END IF;
    IF OLD.status <> 'pending' OR NEW.status = 'pending' THEN
        RAISE EXCEPTION 'resolution % is % and cannot become %', OLD.id, OLD.status, NEW.status
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER resolutions_decide_once AFTER INSERT OR UPDATE ON reconciliation.resolutions
    FOR EACH ROW EXECUTE FUNCTION reconciliation.decide_resolution_once();

-- The history of each difference: every change, written once, in order.
CREATE TABLE reconciliation.difference_events (
    id            uuid        PRIMARY KEY,
    difference_id uuid        NOT NULL REFERENCES reconciliation.differences (id),
    what          text        NOT NULL,
    actor         uuid        NOT NULL,
    resolution_id uuid        REFERENCES reconciliation.resolutions (id),
    detail        text,
    at            timestamptz NOT NULL,
    CONSTRAINT difference_events_what_known CHECK (what IN ('opened', 'proposed', 'approved', 'rejected', 'withdrawn',
        'cancelled', 'closed')),
    CONSTRAINT difference_events_at_is_id_time CHECK (at = uuid_extract_timestamp(id))
);

CREATE INDEX difference_events_difference_idx ON reconciliation.difference_events (difference_id, id);

CREATE TRIGGER participants_keep AFTER UPDATE OR DELETE ON reconciliation.participants
    FOR EACH ROW EXECUTE FUNCTION reconciliation.keep_rows('last_sequence', 'polled_at', 'updated_at');
CREATE TRIGGER files_keep AFTER UPDATE OR DELETE ON reconciliation.files
    FOR EACH ROW EXECUTE FUNCTION reconciliation.keep_rows('status', 'rejection_reason', 'validated_at', 'reconciled_at',
        'ledger_balance', 'in_transit', 'open_amount', 'unexplained', 'matched_lines', 'differences');
CREATE TRIGGER receipts_keep AFTER UPDATE OR DELETE ON reconciliation.receipts
    FOR EACH ROW EXECUTE FUNCTION reconciliation.keep_rows();
CREATE TRIGGER file_lines_keep AFTER UPDATE OR DELETE ON reconciliation.file_lines
    FOR EACH ROW EXECUTE FUNCTION reconciliation.keep_rows();
CREATE TRIGGER ledger_lines_keep AFTER UPDATE OR DELETE ON reconciliation.ledger_lines
    FOR EACH ROW EXECUTE FUNCTION reconciliation.keep_rows();
CREATE TRIGGER element_file_lines_keep AFTER UPDATE OR DELETE ON reconciliation.element_file_lines
    FOR EACH ROW EXECUTE FUNCTION reconciliation.keep_rows();
CREATE TRIGGER element_lines_keep AFTER UPDATE OR DELETE ON reconciliation.element_lines
    FOR EACH ROW EXECUTE FUNCTION reconciliation.keep_rows();
CREATE TRIGGER differences_keep AFTER UPDATE OR DELETE ON reconciliation.differences
    FOR EACH ROW EXECUTE FUNCTION reconciliation.keep_rows('status', 'closed_at', 'closed_how', 'late_by_ms');
CREATE TRIGGER difference_ledger_lines_keep AFTER UPDATE OR DELETE ON reconciliation.difference_ledger_lines
    FOR EACH ROW EXECUTE FUNCTION reconciliation.keep_rows();
CREATE TRIGGER resolutions_keep AFTER UPDATE OR DELETE ON reconciliation.resolutions
    FOR EACH ROW EXECUTE FUNCTION reconciliation.keep_rows('status', 'decided_by', 'decided_at', 'decision_note',
        'cancel_reason', 'entry_id', 'entry_recorded_at');
CREATE TRIGGER difference_events_keep AFTER UPDATE OR DELETE ON reconciliation.difference_events
    FOR EACH ROW EXECUTE FUNCTION reconciliation.keep_rows();

CREATE TRIGGER participants_no_truncate BEFORE TRUNCATE ON reconciliation.participants
    FOR EACH STATEMENT EXECUTE FUNCTION reconciliation.refuse_truncate();
CREATE TRIGGER files_no_truncate BEFORE TRUNCATE ON reconciliation.files
    FOR EACH STATEMENT EXECUTE FUNCTION reconciliation.refuse_truncate();
CREATE TRIGGER receipts_no_truncate BEFORE TRUNCATE ON reconciliation.receipts
    FOR EACH STATEMENT EXECUTE FUNCTION reconciliation.refuse_truncate();
CREATE TRIGGER file_lines_no_truncate BEFORE TRUNCATE ON reconciliation.file_lines
    FOR EACH STATEMENT EXECUTE FUNCTION reconciliation.refuse_truncate();
CREATE TRIGGER ledger_lines_no_truncate BEFORE TRUNCATE ON reconciliation.ledger_lines
    FOR EACH STATEMENT EXECUTE FUNCTION reconciliation.refuse_truncate();
CREATE TRIGGER element_file_lines_no_truncate BEFORE TRUNCATE ON reconciliation.element_file_lines
    FOR EACH STATEMENT EXECUTE FUNCTION reconciliation.refuse_truncate();
CREATE TRIGGER element_lines_no_truncate BEFORE TRUNCATE ON reconciliation.element_lines
    FOR EACH STATEMENT EXECUTE FUNCTION reconciliation.refuse_truncate();
CREATE TRIGGER differences_no_truncate BEFORE TRUNCATE ON reconciliation.differences
    FOR EACH STATEMENT EXECUTE FUNCTION reconciliation.refuse_truncate();
CREATE TRIGGER difference_ledger_lines_no_truncate BEFORE TRUNCATE ON reconciliation.difference_ledger_lines
    FOR EACH STATEMENT EXECUTE FUNCTION reconciliation.refuse_truncate();
CREATE TRIGGER resolutions_no_truncate BEFORE TRUNCATE ON reconciliation.resolutions
    FOR EACH STATEMENT EXECUTE FUNCTION reconciliation.refuse_truncate();
CREATE TRIGGER difference_events_no_truncate BEFORE TRUNCATE ON reconciliation.difference_events
    FOR EACH STATEMENT EXECUTE FUNCTION reconciliation.refuse_truncate();
