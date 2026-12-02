-- A destination's secret is kept sealed by the application (ADR 173): the migration before this one sealed those kept as
-- they were, and from here on a value that is not sealed is refused. A sealed value is longer than any secret of 32
-- characters, so the old rule on the secret's length gives way to this one; the application still makes every secret.
ALTER TABLE webhooks.endpoints
    DROP CONSTRAINT endpoints_secret_length,
    ADD CONSTRAINT endpoints_secret_sealed CHECK (secret ~ '^v1\.[a-z0-9][a-z0-9-]{0,31}\.[A-Za-z0-9_-]{38,}$');
