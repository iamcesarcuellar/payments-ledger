-- The key each organization signs its messages to the rail with, and the rail its messages to it (ADR 174). Until now
-- every key was derived from one root that the ledger and the rail both held; from here on the ledger makes each
-- organization's key when it first enrolls, sends it to the rail once with the enrollment, and keeps it here, sealed by
-- the application with a key of its configuration (ADR 173). The organizations enrolled before keep the key derived for
-- them: the migration that follows seals it here, once. Only the sealing may change, when the configuration's keys rotate,
-- and only the migration job changes it.
CREATE TABLE payments.rail_keys (
    organization_id uuid        PRIMARY KEY REFERENCES identity.organizations (id),
    signing_key     text        NOT NULL,
    created_at      timestamptz NOT NULL,
    CONSTRAINT rail_keys_sealed CHECK (signing_key ~ '^v1\.[a-z0-9][a-z0-9-]{0,31}\.[A-Za-z0-9_-]{38,}$')
);

CREATE TRIGGER rail_keys_keep AFTER UPDATE OR DELETE ON payments.rail_keys
    FOR EACH ROW EXECUTE FUNCTION payments.refuse_changes('signing_key');
CREATE TRIGGER rail_keys_no_truncate BEFORE TRUNCATE ON payments.rail_keys
    FOR EACH STATEMENT EXECUTE FUNCTION payments.refuse_truncate();

GRANT SELECT, INSERT ON payments.rail_keys TO ledger_api, ledger_worker;
