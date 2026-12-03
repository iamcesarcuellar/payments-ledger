package com.iamcesarcuellar.ledger.tests.guarantees;

import java.util.List;

/**
 * The guarantees of the identity schema: people, organizations, memberships, sessions, API tokens, invitations and the
 * security trail.
 */
final class IdentityCases {

    private static final String NEW_ORGANIZATION = "'019b0000-0000-7000-8000-0000000c0001'";
    /** A person of the case's own, and the membership that makes them an owner. */
    private static final String NEW_USER = "'019b0000-0000-7000-8000-0000000c0003'";

    private static final String NEW_MEMBERSHIP = "'019b0000-0000-7000-8000-0000000c0004'";
    /** The scenario's open invitation, to an address nobody registered. */
    private static final String OPEN_INVITATION = "id = ${openInvitation}";
    /** The organization's first owner: the oldest membership with that role. */
    private static final String FIRST_OWNER = "id = (SELECT min(m.id::text)::uuid FROM identity.memberships m "
            + "WHERE m.organization_id = ${org} AND m.role = 'owner')";

    /** The scenario's rows of its security trail: a sign-in, a token created and an invitation sent. */
    private static final String SIGNED_IN = "organization_id = ${org} AND kind = 'signed_in'";

    private static final String TOKEN_CREATED = "organization_id = ${org} AND kind = 'token_created'";
    private static final String INVITED = "organization_id = ${org} AND kind = 'member_invited'";

    private IdentityCases() {}

    static List<Case> cases() {
        return List.of(
                Case.violates("identity.users.users_email_normalized", "an email with capitals")
                        .update("identity.users", "true", "email = upper(email)"),
                Case.violates("identity.users.users_email_normalized", "an email with spaces around it")
                        .update("identity.users", "true", "email = ' ' || email"),
                Case.violates("identity.users.users_email_length", "an email of 2 characters")
                        .update("identity.users", "true", "email = 'a@'"),
                Case.violates("identity.users.users_email_length", "an email of 255 characters")
                        .update("identity.users", "true", "email = repeat('a', 242) || '@example.test'"),
                Case.accepts("identity.users.users_email_length", "an email of 254 characters")
                        .update("identity.users", "true", "email = repeat('a', 241) || '@example.test'"),
                Case.violates("identity.users.users_display_name_length", "an empty name")
                        .update("identity.users", "true", "display_name = ''"),
                Case.violates("identity.users.users_display_name_length", "a name of 121 characters")
                        .update("identity.users", "true", "display_name = repeat('n', 121)"),
                Case.accepts("identity.users.users_display_name_length", "a name of 120 characters")
                        .update("identity.users", "true", "display_name = repeat('n', 120)"),
                Case.violates("identity.users.users_email_key", "a second person with the same email")
                        .copy("identity.users", "true", "id", "uuidv7()"),
                Case.violates("identity.organizations.organizations_name_length", "an empty name")
                        .update("identity.organizations", "id = ${org}", "name = ''"),
                Case.violates("identity.organizations.organizations_name_length", "a name of 121 characters")
                        .update("identity.organizations", "id = ${org}", "name = repeat('o', 121)"),
                Case.accepts("identity.organizations.organizations_name_length", "a name of 120 characters")
                        .update("identity.organizations", "id = ${org}", "name = repeat('o', 120)"),
                Case.violates("identity.organizations.organizations_name_trimmed", "a name with spaces around it")
                        .update("identity.organizations", "id = ${org}", "name = ' ' || name || ' '"),
                Case.violates("identity.memberships.memberships_role_known", "a role that does not exist")
                        .update("identity.memberships", "organization_id = ${org}", "role = 'superuser'"),
                Case.violates("identity.memberships.memberships_member_once", "a person twice in one organization")
                        .copy("identity.memberships", "organization_id = ${org}", "id", "uuidv7()"),
                Case.violates("identity.organizations.organizations_have_an_owner", "an organization with no member")
                        .copy("identity.organizations", "id = ${org}", "id", NEW_ORGANIZATION)
                        .deferred(),
                Case.accepts("identity.organizations.organizations_have_an_owner", "an organization with its owner")
                        .copy("identity.organizations", "id = ${org}", "id", NEW_ORGANIZATION)
                        .copy(
                                "identity.memberships",
                                "organization_id = ${org} AND role = 'owner'",
                                "id",
                                "uuidv7()",
                                "organization_id",
                                NEW_ORGANIZATION)
                        .deferred(),
                Case.violates("identity.memberships.memberships_keep_an_owner", "the last owner demoted")
                        .update("identity.memberships", "organization_id = ${org} AND role = 'owner'", "role = 'admin'")
                        .deferred(),
                Case.violates("identity.memberships.memberships_keep_an_owner", "the last owner removed")
                        .delete("identity.memberships", "organization_id = ${org} AND role = 'owner'")
                        .deferred(),
                Case.accepts("identity.memberships.memberships_keep_an_owner", "the organization changing hands")
                        .copy(
                                "identity.users",
                                "id = (SELECT m.user_id FROM identity.memberships m WHERE m." + FIRST_OWNER + ")",
                                "id",
                                NEW_USER,
                                "email",
                                "'new-owner@example.test'")
                        .copy("identity.memberships", FIRST_OWNER, "id", NEW_MEMBERSHIP, "user_id", NEW_USER)
                        .update(
                                "identity.memberships",
                                "organization_id = ${org} AND role = 'owner' AND id <> " + NEW_MEMBERSHIP,
                                "role = 'admin'")
                        .deferred(),
                Case.violates("identity.sessions.sessions_token_hash_sha256", "a hash of one byte")
                        .update("identity.sessions", "true", "token_hash = '\\x01'::bytea"),
                Case.violates("identity.sessions.sessions_expire_after_creation", "a session that expires as it opens")
                        .update("identity.sessions", "true", "expires_at = created_at"),
                Case.violates("identity.sessions.sessions_token_hash_key", "two sessions with one token")
                        .copy("identity.sessions", "true", "id", "uuidv7()"),
                Case.violates("identity.api_tokens.api_tokens_id_is_v8", "a token whose identifier is a version 7")
                        .copy("identity.api_tokens", "organization_id = ${org}", "id", "uuidv7()"),
                Case.violates("identity.api_tokens.api_tokens_id_is_v8", "a token whose identifier has no variant")
                        .copy(
                                "identity.api_tokens",
                                "organization_id = ${org}",
                                "id",
                                "'019b0000-0000-8000-0000-000000000001'"),
                Case.violates("identity.api_tokens.api_tokens_scopes_format", "a list of scopes with a NULL in it")
                        .update(
                                "identity.api_tokens",
                                "organization_id = ${org}",
                                "scopes = ARRAY['entries.view', NULL]::text[]"),
                Case.violates("identity.api_tokens.api_tokens_name_length", "an empty name")
                        .update("identity.api_tokens", "organization_id = ${org}", "name = ''"),
                Case.violates("identity.api_tokens.api_tokens_name_length", "a name of 81 characters")
                        .update("identity.api_tokens", "organization_id = ${org}", "name = repeat('t', 81)"),
                Case.violates("identity.api_tokens.api_tokens_name_length", "a name with spaces around it")
                        .update("identity.api_tokens", "organization_id = ${org}", "name = ' ' || name"),
                Case.accepts("identity.api_tokens.api_tokens_name_length", "a name of 80 characters, as a new token")
                        .copy(
                                "identity.api_tokens",
                                "organization_id = ${org} AND revoked_at IS NULL",
                                "id",
                                "pg_temp.id_like(id)",
                                "secret_hash",
                                "sha256(secret_hash)",
                                "name",
                                "repeat('t', 80)"),
                Case.violates("identity.api_tokens.api_tokens_prefix_format", "a prefix that is not the secret's")
                        .update("identity.api_tokens", "organization_id = ${org}", "secret_prefix = 'xyz_12345678'"),
                Case.violates("identity.api_tokens.api_tokens_secret_hash_sha256", "a hash of one byte")
                        .update("identity.api_tokens", "organization_id = ${org}", "secret_hash = '\\x01'::bytea"),
                Case.violates("identity.api_tokens.api_tokens_scopes_present", "a token with 65 scopes")
                        .update(
                                "identity.api_tokens",
                                "organization_id = ${org}",
                                "scopes = array_fill('entries.view'::text, ARRAY[65])"),
                Case.accepts("identity.api_tokens.api_tokens_scopes_present", "a token with 64 scopes, as a new token")
                        .copy(
                                "identity.api_tokens",
                                "organization_id = ${org} AND revoked_at IS NULL",
                                "id",
                                "pg_temp.id_like(id)",
                                "secret_hash",
                                "sha256(secret_hash)",
                                "name",
                                "name || ' 64'",
                                "scopes",
                                "array_fill('entries.view'::text, ARRAY[64])"),
                Case.violates("identity.api_tokens.api_tokens_scopes_format", "a scope that is not a permission's code")
                        .update("identity.api_tokens", "organization_id = ${org}", "scopes = '{Entries.View}'"),
                Case.violates(
                                "identity.api_tokens.api_tokens_expire_after_creation",
                                "a token that expires as it is made")
                        .update("identity.api_tokens", "organization_id = ${org}", "expires_at = created_at"),
                Case.violates("identity.api_tokens.api_tokens_used_after_creation", "a use before the token existed")
                        .update(
                                "identity.api_tokens",
                                "organization_id = ${org}",
                                "last_used_at = created_at - interval '1 second'"),
                Case.violates("identity.api_tokens.api_tokens_revocation_complete", "a revocation that names no one")
                        .update(
                                "identity.api_tokens",
                                "organization_id = ${org} AND revoked_at IS NULL",
                                "revoked_at = created_at"),
                Case.violates("identity.api_tokens.api_tokens_revoked_after_creation", "a revocation before the token")
                        .update(
                                "identity.api_tokens",
                                "organization_id = ${org} AND revoked_at IS NULL",
                                "revoked_at = created_at - interval '1 second', revoked_by = created_by"),
                Case.violates("identity.api_tokens.api_tokens_secret_hash_key", "two tokens with one secret")
                        .copy(
                                "identity.api_tokens",
                                "organization_id = ${org}",
                                "id",
                                "pg_temp.id_like(id)",
                                "name",
                                "name || ' copy'"),
                Case.violates("identity.api_tokens.api_tokens_live_name_key", "two live tokens with one name")
                        .copy(
                                "identity.api_tokens",
                                "organization_id = ${org} AND revoked_at IS NULL",
                                "id",
                                "pg_temp.id_like(id)",
                                "secret_hash",
                                "sha256(secret_hash)"),
                Case.accepts("identity.api_tokens.api_tokens_live_name_key", "a revoked token's name, taken again")
                        .copy(
                                "identity.api_tokens",
                                "organization_id = ${org} AND revoked_at IS NOT NULL",
                                "id",
                                "pg_temp.id_like(id)",
                                "secret_hash",
                                "sha256(secret_hash)",
                                "revoked_at",
                                "NULL",
                                "revoked_by",
                                "NULL"),
                Case.violates("identity.api_tokens.api_tokens_keep", "a token deleted")
                        .delete("identity.api_tokens", "organization_id = ${org}")
                        .state("23001"),
                Case.violates("identity.api_tokens.api_tokens_keep", "a token's scopes changed")
                        .update("identity.api_tokens", "organization_id = ${org}", "scopes = '{entries.view}'")
                        .state("23001"),
                Case.violates("identity.api_tokens.api_tokens_keep", "a last use moved back")
                        .sql("UPDATE identity.api_tokens SET last_used_at = created_at + interval '1 hour' "
                                + "WHERE organization_id = ${org} AND revoked_at IS NULL")
                        .update(
                                "identity.api_tokens",
                                "organization_id = ${org} AND revoked_at IS NULL",
                                "last_used_at = created_at + interval '1 minute'")
                        .state("23001"),
                Case.violates("identity.api_tokens.api_tokens_keep", "a revoked token revoked again")
                        .update(
                                "identity.api_tokens",
                                "organization_id = ${org} AND revoked_at IS NOT NULL",
                                "revoked_at = revoked_at + interval '1 second'")
                        .state("23001"),
                Case.violates("identity.api_tokens.api_tokens_no_truncate", "the tokens truncated")
                        .truncate("identity.api_tokens")
                        .saying("identity.api_tokens is never truncated")
                        .state("23001"),
                Case.violates("identity.attempts.attempts_kind_known", "a kind of attempt nobody counts")
                        .sql("INSERT INTO identity.attempts VALUES "
                                + "('password-reset', sha256('\\x01'::bytea), 1, now(), now())"),
                Case.violates("identity.attempts.attempts_key_hash_sha256", "a key of one byte")
                        .sql(
                                "INSERT INTO identity.attempts VALUES ('sign-in-account', '\\x01'::bytea, 1, now(), now())"),
                Case.violates("identity.attempts.attempts_counted", "a row that counts no attempt")
                        .sql("INSERT INTO identity.attempts VALUES "
                                + "('sign-in-origin', sha256('\\x02'::bytea), 0, now(), now())"),
                Case.accepts("identity.attempts.attempts_counted", "a row that counts one attempt")
                        .sql("INSERT INTO identity.attempts VALUES "
                                + "('registration-origin', sha256('\\x03'::bytea), 1, now(), now())"),
                Case.violates("identity.invitations.invitations_email_normalized", "an address with capitals")
                        .update("identity.invitations", OPEN_INVITATION, "email = upper(email)"),
                Case.violates("identity.invitations.invitations_email_normalized", "an address with spaces around it")
                        .update("identity.invitations", OPEN_INVITATION, "email = ' ' || email"),
                Case.violates("identity.invitations.invitations_email_length", "an address of 255 characters")
                        .update("identity.invitations", OPEN_INVITATION, "email = repeat('a', 242) || '@example.test'"),
                Case.accepts("identity.invitations.invitations_email_length", "an address of 254 characters")
                        .update("identity.invitations", OPEN_INVITATION, "email = repeat('a', 241) || '@example.test'"),
                Case.violates("identity.invitations.invitations_role_known", "a role nobody holds")
                        .update("identity.invitations", OPEN_INVITATION, "role = 'auditor'"),
                Case.violates("identity.invitations.invitations_accepted_together", "accepted by nobody")
                        .update("identity.invitations", OPEN_INVITATION, "accepted_at = invited_at"),
                Case.violates("identity.invitations.invitations_ends_once", "accepted and cancelled")
                        .update(
                                "identity.invitations",
                                OPEN_INVITATION,
                                "accepted_by = invited_by, accepted_at = invited_at, cancelled_at = invited_at"),
                Case.violates("identity.invitations.invitations_one_open", "an address invited twice at once")
                        .copy("identity.invitations", OPEN_INVITATION, "id", "uuidv7()"),
                Case.accepts("identity.invitations.invitations_one_open", "an address invited again once cancelled")
                        .update("identity.invitations", OPEN_INVITATION, "cancelled_at = invited_at")
                        .copy(
                                "identity.invitations",
                                "id = ${openInvitation}",
                                "id",
                                "uuidv7()",
                                "cancelled_at",
                                "NULL"),
                Case.violates(
                                "identity.security_events.security_events_id_is_v7",
                                "a row whose identifier is a version 4")
                        .copy("identity.security_events", SIGNED_IN, "id", "gen_random_uuid()"),
                Case.violates("identity.security_events.security_events_kind_known", "a kind the trail does not keep")
                        .copy("identity.security_events", SIGNED_IN, "id", "uuidv7()", "kind", "'password_read'"),
                Case.violates("identity.security_events.security_events_role_known", "a role nobody holds")
                        .copy("identity.security_events", INVITED, "id", "uuidv7()", "role", "'auditor'"),
                Case.violates(
                                "identity.security_events.security_events_previous_role_known",
                                "a former role nobody holds")
                        .copy("identity.security_events", INVITED, "id", "uuidv7()", "previous_role", "'auditor'"),
                Case.violates("identity.security_events.security_events_wait_on_waits", "a wait of no seconds")
                        .copy(
                                "identity.security_events",
                                SIGNED_IN,
                                "id",
                                "uuidv7()",
                                "kind",
                                "'sign_in_wait_imposed'",
                                "actor_id",
                                "NULL",
                                "wait_seconds",
                                "0"),
                Case.violates("identity.security_events.security_events_wait_on_waits", "a wait without its seconds")
                        .copy(
                                "identity.security_events",
                                SIGNED_IN,
                                "id",
                                "uuidv7()",
                                "kind",
                                "'registration_wait_imposed'",
                                "actor_id",
                                "NULL",
                                "wait_seconds",
                                "NULL"),
                Case.accepts("identity.security_events.security_events_wait_on_waits", "a wait of one second")
                        .copy(
                                "identity.security_events",
                                SIGNED_IN,
                                "id",
                                "uuidv7()",
                                "kind",
                                "'sign_in_wait_imposed'",
                                "actor_id",
                                "NULL",
                                "wait_seconds",
                                "1"),
                Case.violates("identity.security_events.security_events_wait_on_waits", "a sign-in with a wait")
                        .copy("identity.security_events", SIGNED_IN, "id", "uuidv7()", "wait_seconds", "30"),
                Case.violates(
                                "identity.security_events.security_events_organization_kinds",
                                "a token created by nobody")
                        .copy("identity.security_events", TOKEN_CREATED, "id", "uuidv7()", "actor_id", "NULL"),
                Case.violates(
                                "identity.security_events.security_events_organization_kinds",
                                "a token created outside any organization")
                        .copy("identity.security_events", TOKEN_CREATED, "id", "uuidv7()", "organization_id", "NULL"),
                Case.violates(
                                "identity.security_events.security_events_organization_kinds",
                                "a role changed of nobody and nothing")
                        .copy(
                                "identity.security_events",
                                INVITED,
                                "id",
                                "uuidv7()",
                                "kind",
                                "'role_changed'",
                                "subject_id",
                                "NULL",
                                "user_id",
                                "NULL"),
                Case.violates("identity.security_events.security_events_person_kinds", "a sign-in of nobody")
                        .copy("identity.security_events", SIGNED_IN, "id", "uuidv7()", "user_id", "NULL"),
                Case.violates("identity.security_events.security_events_person_kinds", "a sign-in by someone else")
                        .copy("identity.security_events", SIGNED_IN, "id", "uuidv7()", "actor_id", "uuidv7()"),
                Case.violates("identity.security_events.security_events_insert_only", "a row changed")
                        .update("identity.security_events", SIGNED_IN, "address = '192.0.2.1'")
                        .saying("on identity.security_events refused")
                        .state("23001"),
                Case.violates("identity.security_events.security_events_insert_only", "a row deleted")
                        .delete("identity.security_events", SIGNED_IN)
                        .saying("on identity.security_events refused")
                        .state("23001"),
                Case.violates("identity.security_events.security_events_no_truncate", "the trail truncated")
                        .truncate("identity.security_events")
                        .saying("identity.security_events is never truncated")
                        .state("23001"));
    }
}
