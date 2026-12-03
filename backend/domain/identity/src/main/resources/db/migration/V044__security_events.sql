-- The security trail (ADR 181): sign-ins that succeeded and failed, the waits failures imposed, sign-outs, tokens created
-- and revoked, invitations, changes of role, members removed, and the decisions on adjustments. Each row is written in
-- the transaction of the change it records, and no row ever changes or goes away.
--
-- A change inside an organization is that organization's. A person's sign-in, sign-out, failure or wait is written once
-- for each organization the person belongs to at that moment, so that an organization sees those of its members while
-- they are; with no organization, once, and no organization sees it. The address is the client's, as the API saw it.
CREATE TABLE identity.security_events (
    id              uuid    PRIMARY KEY,
    kind            text    NOT NULL,
    organization_id uuid    REFERENCES identity.organizations (id),
    actor_id        uuid,
    user_id         uuid    REFERENCES identity.users (id),
    subject_id      uuid,
    role            text,
    previous_role   text,
    wait_seconds    integer,
    address         inet,
    CONSTRAINT security_events_id_is_v7 CHECK (uuid_extract_version(id) IS NOT DISTINCT FROM 7),
    CONSTRAINT security_events_kind_known CHECK (kind IN (
        'signed_in', 'sign_in_failed', 'sign_in_wait_imposed', 'registration_wait_imposed', 'signed_out',
        'token_created', 'token_revoked', 'member_invited', 'invitation_cancelled', 'invitation_accepted',
        'role_changed', 'member_removed', 'adjustment_approved', 'adjustment_rejected')),
    CONSTRAINT security_events_role_known CHECK (role IN ('owner', 'admin', 'operator', 'viewer')),
    CONSTRAINT security_events_previous_role_known CHECK (previous_role IN ('owner', 'admin', 'operator', 'viewer')),
    CONSTRAINT security_events_wait_on_waits CHECK (CASE
        WHEN kind IN ('sign_in_wait_imposed', 'registration_wait_imposed') THEN coalesce(wait_seconds > 0, false)
        ELSE wait_seconds IS NULL END),
    CONSTRAINT security_events_organization_kinds CHECK (kind NOT IN (
        'token_created', 'token_revoked', 'member_invited', 'invitation_cancelled', 'invitation_accepted',
        'role_changed', 'member_removed', 'adjustment_approved', 'adjustment_rejected')
        OR (organization_id IS NOT NULL AND actor_id IS NOT NULL AND (subject_id IS NOT NULL OR user_id IS NOT NULL))),
    CONSTRAINT security_events_person_kinds CHECK (kind NOT IN ('signed_in', 'signed_out')
        OR (user_id IS NOT NULL AND actor_id IS NOT DISTINCT FROM user_id))
);

CREATE INDEX security_events_organization_idx ON identity.security_events (organization_id, id DESC);

CREATE FUNCTION identity.refuse_change() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% on %.% refused: its rows never change', TG_OP, TG_TABLE_SCHEMA, TG_TABLE_NAME
        USING ERRCODE = 'restrict_violation';
END
$$;

CREATE TRIGGER security_events_insert_only BEFORE UPDATE OR DELETE ON identity.security_events
    FOR EACH ROW EXECUTE FUNCTION identity.refuse_change();
CREATE TRIGGER security_events_no_truncate BEFORE TRUNCATE ON identity.security_events
    FOR EACH STATEMENT EXECUTE FUNCTION identity.refuse_truncate();

-- The API writes and reads it; the worker never does (ADR 176).
GRANT SELECT, INSERT ON identity.security_events TO ledger_api;
