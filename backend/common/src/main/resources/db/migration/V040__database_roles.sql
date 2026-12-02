-- The database's roles (ADR 176). Until this migration every service connected as the database's administrator, the
-- role that owns every object and may switch any rule off. From here on:
--   ledger_owner    owns every schema of the product and everything in it, and nothing else; it cannot log in: the
--                   migration jobs log in as the administrator and become it to run every migration after this one;
--   ledger_api      the API: what its code reads and writes, table by table, and for updates column by column;
--   ledger_worker   the worker: the same, without the people's tables but for purging old sessions and counts;
--   rail_simulator  the simulator: its own schemas only, granted by its own migrations; nothing of the ledger's.
-- No service role owns an object, may create one, or may update or delete what the triggers keep: a statement slipped
-- into a service can neither switch a trigger off nor change the past. The passwords are not here: the migration job
-- sets them from its configuration.

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ledger_owner') THEN
        CREATE ROLE ledger_owner;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ledger_api') THEN
        CREATE ROLE ledger_api;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ledger_worker') THEN
        CREATE ROLE ledger_worker;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'rail_simulator') THEN
        CREATE ROLE rail_simulator;
    END IF;
END
$$;

-- Whatever existed before, the attributes are these.
ALTER ROLE ledger_owner NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS NOINHERIT;
ALTER ROLE ledger_api LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS NOINHERIT;
ALTER ROLE ledger_worker LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS NOINHERIT;
ALTER ROLE rail_simulator LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS NOINHERIT;

-- Every schema of the product in this database, with its tables, sequences and functions, now belongs to the owner. The
-- sequences of identity columns follow their tables, and what belongs to an extension stays the extension's. The
-- history of these migrations passes to the owner after this one, from the migration job: Flyway holds it locked while
-- a migration runs, so this migration cannot take it.
DO $$
DECLARE
    item record;
BEGIN
    FOR item IN
        SELECT nspname FROM pg_namespace
        WHERE nspname IN ('common', 'identity', 'accounts', 'ledger', 'payments', 'payouts', 'pricing', 'reconciliation',
                          'webhooks', 'rail', 'bank', 'receiver')
    LOOP
        EXECUTE format('ALTER SCHEMA %I OWNER TO ledger_owner', item.nspname);
    END LOOP;
    FOR item IN
        SELECT n.nspname, c.relname, c.relkind
        FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
        WHERE n.nspname IN ('common', 'identity', 'accounts', 'ledger', 'payments', 'payouts', 'pricing',
                            'reconciliation', 'webhooks', 'rail', 'bank', 'receiver')
          AND c.relkind IN ('r', 'p', 'S')
          AND NOT EXISTS (SELECT 1 FROM pg_depend d
                          WHERE d.objid = c.oid AND d.classid = 'pg_class'::regclass AND d.deptype IN ('a', 'i', 'e'))
    LOOP
        IF item.relkind = 'S' THEN
            EXECUTE format('ALTER SEQUENCE %I.%I OWNER TO ledger_owner', item.nspname, item.relname);
        ELSE
            EXECUTE format('ALTER TABLE %I.%I OWNER TO ledger_owner', item.nspname, item.relname);
        END IF;
    END LOOP;
    FOR item IN
        SELECT p.oid::regprocedure AS routine
        FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
        WHERE n.nspname IN ('common', 'identity', 'accounts', 'ledger', 'payments', 'payouts', 'pricing',
                            'reconciliation', 'webhooks', 'rail', 'bank', 'receiver')
          AND NOT EXISTS (SELECT 1 FROM pg_depend d
                          WHERE d.objid = p.oid AND d.classid = 'pg_proc'::regclass AND d.deptype = 'e')
    LOOP
        EXECUTE format('ALTER ROUTINE %s OWNER TO ledger_owner', item.routine);
    END LOOP;
    -- The owner creates the schemas of later migrations, the simulator's on a database migrated afresh among them.
    EXECUTE format('GRANT CREATE ON DATABASE %I TO ledger_owner', current_database());
    -- Only the product's roles connect, and none of them keeps temporary tables.
    EXECUTE format('REVOKE ALL ON DATABASE %I FROM PUBLIC', current_database());
    EXECUTE format('GRANT CONNECT ON DATABASE %I TO ledger_api, ledger_worker, rail_simulator', current_database());
END
$$;

-- The services read and write through the schemas of their code; neither may create anything in them. Each module
-- grants what its code needs in its own schema, in its migration that follows this one (40.1 to 40.8); here, common's:
-- events, idempotency, invariants and the jobs' state.
GRANT USAGE ON SCHEMA common TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON common.consumer_lag TO ledger_api, ledger_worker;
GRANT UPDATE (committed_offset, end_offset, measured_at) ON common.consumer_lag TO ledger_api, ledger_worker;
GRANT SELECT ON common.event_coverage TO ledger_api, ledger_worker;
GRANT SELECT, INSERT, DELETE ON common.idempotency_keys TO ledger_api, ledger_worker;
GRANT UPDATE (operation, fingerprint, created_at, expires_at, status_code, location, body) ON common.idempotency_keys
    TO ledger_api, ledger_worker;
GRANT SELECT, INSERT, DELETE ON common.inbox TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON common.invariant_evaluations TO ledger_api, ledger_worker;
GRANT UPDATE (activity_position, finished_at, running_since, running_trigger, started_at, trigger)
    ON common.invariant_evaluations TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON common.invariant_failures TO ledger_api, ledger_worker;
GRANT UPDATE (evaluations, examples, last_figures, last_seen_at, recovered_at) ON common.invariant_failures
    TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON common.invariant_results TO ledger_api, ledger_worker;
GRANT UPDATE (status, figures, examples, reason, note, checked_since, evaluated_at, trigger) ON common.invariant_results
    TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON common.job_status TO ledger_api, ledger_worker;
GRANT UPDATE (enabled, last_succeeded_at, last_failed_at, last_failure, pending, oldest_pending_at, details, measured_at)
    ON common.job_status TO ledger_api, ledger_worker;
GRANT SELECT, INSERT, DELETE ON common.outbox TO ledger_api, ledger_worker;
GRANT UPDATE (published_at) ON common.outbox TO ledger_api, ledger_worker;
GRANT SELECT ON common.outbox_lanes TO ledger_api, ledger_worker;
GRANT UPDATE (last_claimed_at, stopped_at, stopped_by_event, stopped_reason) ON common.outbox_lanes
    TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON common.outbox_sent TO ledger_api, ledger_worker;
GRANT UPDATE (last_position, sent_at) ON common.outbox_sent TO ledger_api, ledger_worker;

-- Every later migration runs as the owner: the migration job becomes it once this one has created it (ADR 176).
