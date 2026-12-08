-- What the database does while a run lasts, every second: one line for each figure, "instant,kind,name,value".
--   session   the connections of each role, by state;
--   wait      what each active session waits for at that instant, by role; "running" when it waits for nothing;
--   counter   counters that only grow: commits, rollbacks, deadlocks, pages, WAL and its trips to the disk;
--   backlog   what waits: the outbox, each consumer's lag as the worker last measured it, the deltas to fold.
\pset format unaligned
\pset tuples_only on
\pset fieldsep ','
SET application_name = 'load-watch';
SELECT round(extract(epoch FROM statement_timestamp()) * 1000), kind, name, value
FROM (
    SELECT 'session' AS kind, usename || ' ' || state AS name, count(*)::numeric AS value
    FROM pg_stat_activity
    WHERE usename IN ('ledger_api', 'ledger_worker', 'rail_simulator') AND state IS NOT NULL
    GROUP BY 2
    UNION ALL
    SELECT 'wait', usename || ' ' || coalesce(wait_event_type || ':' || wait_event, 'running'), count(*)
    FROM pg_stat_activity
    WHERE usename IN ('ledger_api', 'ledger_worker', 'rail_simulator') AND state = 'active'
    GROUP BY 2
    UNION ALL
    SELECT 'counter', figure.name, figure.value
    FROM pg_stat_database d,
        LATERAL (VALUES ('commits', d.xact_commit::numeric), ('rollbacks', d.xact_rollback), ('deadlocks', d.deadlocks),
                        ('blocksRead', d.blks_read), ('blocksHit', d.blks_hit)) AS figure (name, value)
    WHERE d.datname = 'ledger'
    UNION ALL
    SELECT 'counter', figure.name, figure.value
    FROM pg_stat_wal w, LATERAL (VALUES ('walRecords', w.wal_records::numeric), ('walBytes', w.wal_bytes)) AS figure (name, value)
    UNION ALL
    SELECT 'counter', figure.name, figure.value
    FROM (SELECT sum(fsyncs) AS syncs, sum(fsync_time) AS time FROM pg_stat_io WHERE object = 'wal') w,
        LATERAL (VALUES ('walSyncs', w.syncs), ('walSyncMs', round(w.time::numeric))) AS figure (name, value)
    UNION ALL
    SELECT 'backlog', 'outbox', count(*) FROM common.outbox WHERE published_at IS NULL
    UNION ALL
    SELECT 'backlog', consumer, sum(greatest(0, end_offset - committed_offset)) FROM common.consumer_lag GROUP BY consumer
    UNION ALL
    SELECT 'backlog', 'deltas', count(*) FROM ledger.balance_deltas
) AS figures;
\watch 1
