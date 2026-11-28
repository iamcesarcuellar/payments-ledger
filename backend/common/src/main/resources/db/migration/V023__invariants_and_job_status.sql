-- The invariants and the state of the background jobs (ADR 115, 116). Both belong to the common platform module, which
-- reunites what every module checks and measures, so they live in its schema. The invariants are checks the product makes
-- on its own data: they detect an inconsistency, they do not prevent it (the constraints of each schema and the way the
-- money path writes do) and they repair nothing.

-- 1. One row per organization whose invariants were ever evaluated: whether an evaluation holds it now (since when and on
--    whose request), what the last finished one was, and the newest position of the outbox it covered, so that the
--    worker's job evaluates again only an organization with activity after it. An evaluation takes the row by setting
--    running_since and lets it go when it ends; one that died leaves it to be taken after the lease.
CREATE TABLE common.invariant_evaluations (
    organization_id   uuid        PRIMARY KEY,
    running_since     timestamptz,
    running_trigger   text,
    started_at        timestamptz,
    finished_at       timestamptz,
    trigger           text,
    activity_position bigint      NOT NULL DEFAULT 0,
    CONSTRAINT invariant_evaluations_running CHECK ((running_since IS NULL) = (running_trigger IS NULL)),
    CONSTRAINT invariant_evaluations_trigger_known CHECK (
        trigger IN ('job', 'request', 'command') AND running_trigger IN ('job', 'request', 'command')),
    CONSTRAINT invariant_evaluations_last CHECK ((started_at IS NULL) = (finished_at IS NULL)
        AND (started_at IS NULL) = (trigger IS NULL) AND finished_at >= started_at),
    CONSTRAINT invariant_evaluations_position CHECK (activity_position >= 0)
);

-- 2. The last result of every rule in every organization: its status, the numbers it compared (integers by name), the
--    identifiers it gives as examples of what does not meet it (never data about people), the reason when it cannot be
--    evaluated now, and when and on whose request it was evaluated.
CREATE TABLE common.invariant_results (
    organization_id uuid        NOT NULL,
    invariant       text        NOT NULL,
    status          text        NOT NULL,
    figures         jsonb       NOT NULL,
    examples        jsonb       NOT NULL,
    reason          text,
    note            text,
    checked_since   timestamptz,
    evaluated_at    timestamptz NOT NULL,
    trigger         text        NOT NULL,
    CONSTRAINT invariant_results_pkey PRIMARY KEY (organization_id, invariant),
    CONSTRAINT invariant_results_invariant_format CHECK (invariant ~ '^[a-z]+(-[a-z]+)*$'),
    CONSTRAINT invariant_results_status_known CHECK (status IN ('holds', 'fails', 'not_evaluable')),
    -- A rule that cannot be evaluated now says why; one that can says nothing of the kind.
    CONSTRAINT invariant_results_reason CHECK ((status = 'not_evaluable') = (reason IS NOT NULL)),
    CONSTRAINT invariant_results_reason_format CHECK (reason ~ '^[a-z]+(_[a-z]+)*(,[a-z]+(_[a-z]+)*)*$'),
    CONSTRAINT invariant_results_note_format CHECK (note ~ '^[a-z]+(_[a-z]+)*(,[a-z]+(_[a-z]+)*)*$'),
    CONSTRAINT invariant_results_figures CHECK (jsonb_typeof(figures) = 'object'),
    -- Only a failure gives examples, and never more than twenty identifiers.
    CONSTRAINT invariant_results_examples CHECK (jsonb_typeof(examples) = 'array' AND jsonb_array_length(examples) <= 20
        AND (status = 'fails' OR jsonb_array_length(examples) = 0)),
    CONSTRAINT invariant_results_trigger_known CHECK (trigger IN ('job', 'request', 'command'))
);

-- 3. The history of failures: one row for each period during which a rule failed in an organization, from the first
--    evaluation that saw it fail (failing_since, the instant of its identifier) to the first that saw it hold again
--    (recovered_at), with the numbers of the first and of the last failing evaluation. A rule that cannot be evaluated
--    leaves the period as it is. At most one period is open per rule and organization.
CREATE TABLE common.invariant_failures (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL,
    invariant       text        NOT NULL,
    failing_since   timestamptz NOT NULL,
    last_seen_at    timestamptz NOT NULL,
    recovered_at    timestamptz,
    first_figures   jsonb       NOT NULL,
    last_figures    jsonb       NOT NULL,
    examples        jsonb       NOT NULL,
    evaluations     integer     NOT NULL DEFAULT 1,
    CONSTRAINT invariant_failures_invariant_format CHECK (invariant ~ '^[a-z]+(-[a-z]+)*$'),
    CONSTRAINT invariant_failures_since_is_id_time CHECK (failing_since = uuid_extract_timestamp(id)),
    CONSTRAINT invariant_failures_in_order CHECK (last_seen_at >= failing_since AND recovered_at >= last_seen_at),
    CONSTRAINT invariant_failures_figures CHECK (jsonb_typeof(first_figures) = 'object' AND jsonb_typeof(last_figures) = 'object'),
    CONSTRAINT invariant_failures_examples CHECK (jsonb_typeof(examples) = 'array' AND jsonb_array_length(examples) <= 20),
    CONSTRAINT invariant_failures_evaluations CHECK (evaluations >= 1)
);

CREATE UNIQUE INDEX invariant_failures_one_open ON common.invariant_failures (organization_id, invariant)
    WHERE recovered_at IS NULL;
CREATE INDEX invariant_failures_organization_idx ON common.invariant_failures (organization_id, id);

-- A failure is never deleted. While it is open, only what the evaluations that still see it fail add (when it was last
-- seen, its last numbers and examples, how many evaluations) and its recovery change; once recovered, nothing changes.
CREATE FUNCTION common.keep_invariant_failure() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'rows of %.% are never deleted', TG_TABLE_SCHEMA, TG_TABLE_NAME
            USING ERRCODE = 'restrict_violation';
    END IF;
    IF OLD.recovered_at IS NOT NULL THEN
        RAISE EXCEPTION 'failure % recovered and never changes again', OLD.id USING ERRCODE = 'restrict_violation';
    END IF;
    IF (to_jsonb(NEW) - ARRAY['last_seen_at', 'last_figures', 'examples', 'evaluations', 'recovered_at'])
            IS DISTINCT FROM (to_jsonb(OLD) - ARRAY['last_seen_at', 'last_figures', 'examples', 'evaluations', 'recovered_at'])
            OR NEW.last_seen_at < OLD.last_seen_at OR NEW.evaluations < OLD.evaluations THEN
        RAISE EXCEPTION 'in %.% only what later evaluations add and the recovery change', TG_TABLE_SCHEMA, TG_TABLE_NAME
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER invariant_failures_kept AFTER UPDATE OR DELETE ON common.invariant_failures
    FOR EACH ROW EXECUTE FUNCTION common.keep_invariant_failure();
CREATE TRIGGER invariant_failures_no_truncate BEFORE TRUNCATE ON common.invariant_failures
    FOR EACH STATEMENT EXECUTE FUNCTION common.refuse_truncate();

-- 4. The background jobs as the worker last measured them, one row per job: whether it is switched on, when it last
--    finished a run well and last failed (the class of the failure only), what it has pending and since when, other
--    counts that tell more, and the instant of the measurement. Counts and instants of the whole system: never data of an
--    organization.
CREATE TABLE common.job_status (
    job               text        PRIMARY KEY,
    enabled           boolean     NOT NULL,
    last_succeeded_at timestamptz,
    last_failed_at    timestamptz,
    last_failure      text,
    pending           bigint      NOT NULL,
    oldest_pending_at timestamptz,
    details           jsonb       NOT NULL,
    measured_at       timestamptz NOT NULL,
    CONSTRAINT job_status_name_format CHECK (job ~ '^[a-z]+(-[a-z]+)*$'),
    CONSTRAINT job_status_pending CHECK (pending >= 0 AND (pending > 0 OR oldest_pending_at IS NULL)),
    CONSTRAINT job_status_failure CHECK ((last_failed_at IS NULL) = (last_failure IS NULL)),
    CONSTRAINT job_status_failure_format CHECK (last_failure ~ '^[A-Za-z0-9_$.]{1,200}$'),
    CONSTRAINT job_status_details CHECK (jsonb_typeof(details) = 'object')
);
