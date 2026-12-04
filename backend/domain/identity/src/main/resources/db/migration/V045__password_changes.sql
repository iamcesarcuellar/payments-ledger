-- A person changes their own password (ADR 205): the security trail keeps each change and each wrong current password,
-- as it keeps sign-ins, once for each organization the person belongs to at that moment, and the person is the actor.
ALTER TABLE identity.security_events
    DROP CONSTRAINT security_events_kind_known,
    ADD CONSTRAINT security_events_kind_known CHECK (kind IN (
        'signed_in', 'sign_in_failed', 'sign_in_wait_imposed', 'registration_wait_imposed', 'signed_out',
        'password_changed', 'password_change_failed',
        'token_created', 'token_revoked', 'member_invited', 'invitation_cancelled', 'invitation_accepted',
        'role_changed', 'member_removed', 'adjustment_approved', 'adjustment_rejected')),
    DROP CONSTRAINT security_events_person_kinds,
    ADD CONSTRAINT security_events_person_kinds CHECK (
        kind NOT IN ('signed_in', 'signed_out', 'password_changed', 'password_change_failed')
        OR (user_id IS NOT NULL AND actor_id IS NOT DISTINCT FROM user_id));
