package com.iamcesarcuellar.ledger.identity.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.iamcesarcuellar.ledger.common.ids.ActorKind;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.identity.RolePermissions;
import com.iamcesarcuellar.ledger.identity.internal.ApiTokenView;
import com.iamcesarcuellar.ledger.identity.internal.InvitationService.InvitationView;
import com.iamcesarcuellar.ledger.identity.internal.MeView;
import com.iamcesarcuellar.ledger.identity.internal.MemberView;
import com.iamcesarcuellar.ledger.identity.internal.OrganizationMembershipView;
import com.iamcesarcuellar.ledger.identity.internal.SecurityEventKind;
import com.iamcesarcuellar.ledger.identity.internal.SecurityTrailService.SecurityEventView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Response bodies of the identity endpoints. Collections are wrapped so that paging can be added later. */
public final class IdentityResponses {

    private IdentityResponses() {}

    public record ItemsResponse<T>(
            @Schema(description = "The items, in the order the operation's description gives.")
            List<T> items) {}

    /**
     * A row of the organization's security trail (ADR 181). {@code actorId} is who acted, of the kind {@code actorKind},
     * and is null when nobody is known, as in a failed sign-in; {@code userId} is the person it concerns: who signed
     * in or failed to, whose role changed, who was removed; {@code subjectId} is the token, the invitation or the
     * adjustment; {@code role} is the role given and {@code previousRole} the one before; {@code waitSeconds} is the
     * wait a failure imposed; {@code address} is the client's address as the API saw it.
     */
    public record SecurityEventResponse(
            @Schema(description = "The security event's identifier.")
            UUID id,

            @Schema(
                    description = "What happened. `signed_in`: a person signed in, a registration's first sign-in "
                            + "included; `sign_in_failed`: a sign-in with the e-mail address of the person in `userId` "
                            + "failed; `sign_in_wait_imposed`: a failed sign-in or a wrong current password imposed a "
                            + "wait on the account or on the IP address it came from; `registration_wait_imposed`: "
                            + "registrations from one IP address imposed a wait on it, a row of no organization that "
                            + "this trail never shows; `signed_out`: a person signed out; `password_changed`: a person "
                            + "changed their own password, and their other sessions ended; `password_change_failed`: "
                            + "a person gave a wrong current password, and their password did not change; "
                            + "`token_created`: a member created an API token; `token_revoked`: an API token was "
                            + "revoked, by a member or with its creator's removal; `member_invited`: a member invited "
                            + "an e-mail address with a role; `invitation_cancelled`: a member cancelled an open "
                            + "invitation; `invitation_accepted`: a person accepted an invitation and became a "
                            + "member; `role_changed`: a member's role changed; `member_removed`: a member was "
                            + "removed from the organization; `adjustment_approved`: a person approved a proposed "
                            + "adjustment, which recorded its entry; `adjustment_rejected`: a person rejected a "
                            + "proposed adjustment.")
            SecurityEventKind kind,

            @Schema(description = "When the event happened, to the millisecond.")
            Instant occurredAt,

            @Schema(
                    description = "Who acted, of the kind `actorKind` names. Null on `sign_in_failed`, "
                            + "`sign_in_wait_imposed` and `registration_wait_imposed`.")
            UUID actorId,

            @Schema(
                    description = "The kind of actor `actorId` is; null when `actorId` is null. `person`: a person "
                            + "signed in with a session; `token`: an API token of the organization; `system`: the "
                            + "system itself, for what no person or token does. In this trail it is always `person` "
                            + "when set: only people do what the trail records.")
            ActorKind actorKind,

            @Schema(
                    description = "The person whose account or membership the event is about; null on "
                            + "`token_created`, `token_revoked`, `member_invited`, `invitation_cancelled`, "
                            + "`adjustment_approved` and `adjustment_rejected`.")
            UUID userId,

            @Schema(
                    description = "What the event is about besides a person: the API token on `token_created` and "
                            + "`token_revoked`, the invitation on `member_invited`, `invitation_cancelled` and "
                            + "`invitation_accepted`, the adjustment on `adjustment_approved` and "
                            + "`adjustment_rejected`; null on every other kind.")
            UUID subjectId,

            @Schema(
                    description = "The role given: the invitation's on `member_invited`, `invitation_cancelled` "
                            + "and `invitation_accepted`, the new one on `role_changed`; null on every other kind. "
                            + "`owner`: every permission; `admin`: every permission but `ownership.manage`; "
                            + "`operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, "
                            + "`payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every "
                            + "permission ending in `.view` but `personal.data.view`, `tokens.view` and "
                            + "`security.view`.")
            Role role,

            @Schema(
                    description = "The role held before: on `role_changed` and `member_removed`; null on every "
                            + "other kind. "
                            + "`owner`: every permission; `admin`: every permission but `ownership.manage`; "
                            + "`operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, "
                            + "`payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every "
                            + "permission ending in `.view` but `personal.data.view`, `tokens.view` and "
                            + "`security.view`.")
            Role previousRole,

            @Schema(
                    description = "The wait imposed, in whole seconds rounded up, at least 1. Null on every kind "
                            + "but `sign_in_wait_imposed` and `registration_wait_imposed`.")
            Integer waitSeconds,

            @Schema(
                    description = "The IP address the request came from, as the API resolves it: an address a "
                            + "proxy forwards counts only when that proxy is trusted. Null for a row written outside a "
                            + "request.")
            String address) {

        static SecurityEventResponse of(SecurityEventView event) {
            return new SecurityEventResponse(
                    event.id(),
                    event.kind(),
                    event.occurredAt(),
                    event.actorId(),
                    Actors.kindOf(event.actorId()),
                    event.userId(),
                    event.subjectId(),
                    event.role(),
                    event.previousRole(),
                    event.waitSeconds(),
                    event.address());
        }
    }

    /** A page of the security trail, newest first; {@code nextCursor} asks for the next one, and is null at the end. */
    public record SecurityEventPageResponse(
            @Schema(description = "The page's security events, newest first.")
            List<SecurityEventResponse> items,

            @Schema(description = "The cursor of the next page, passed back as `cursor`; null on the last page.")
            String nextCursor) {}

    /**
     * What the panel shows before anyone signs in (ADR 157, 160): the length a new password must have, and whether this
     * is a local stack, where the demo's sample accounts may exist.
     */
    public record AuthSettingsResponse(
            @Schema(
                    description = "The fewest characters a new password may have, counted as Unicode code points: "
                            + "15 with the server's defaults.")
            int passwordMinLength,

            @Schema(
                    description = "The most characters a new password may have, counted as Unicode code points: "
                            + "128 with the server's defaults.")
            int passwordMaxLength,

            @Schema(
                    description = "True when the API runs as a local stack, where the demo's sample accounts, "
                            + "whose password is published, may exist; false otherwise.")
            boolean sampleAccounts) {}

    public record UserResponse(
            @Schema(description = "The user's identifier.") UUID id,

            @Schema(description = "The e-mail address the person signs in with, trimmed and in lower case.")
            String email,

            @Schema(description = "The person's name, as given at registration, without the spaces around it.")
            String displayName) {}

    /**
     * An organization as seen by the caller: their role in it and what they may do. For an API token, the role is its
     * creator's and the permissions are what the token may do: its scopes within that role.
     */
    public record OrganizationResponse(
            @Schema(
                    description = "The organization's identifier; send it in the `Organization-Id` header to act on "
                            + "the organization.")
            UUID id,

            @Schema(description = "The organization's name.")
            String name,

            @Schema(
                    description = "The caller's role in the organization; for an API token, the role its creator "
                            + "holds now. "
                            + "`owner`: every permission; `admin`: every permission but `ownership.manage`; "
                            + "`operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, "
                            + "`payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every "
                            + "permission ending in `.view` but `personal.data.view`, `tokens.view` and "
                            + "`security.view`.")
            Role role,

            @Schema(
                    description =
                            "What the caller may do in the organization: for a person, every permission "
                                    + "their role grants; for an API token, its scopes that its creator's role grants, never "
                                    + "one only a person holds. The codes come in the order listed here. "
                                    + "`organization.view`: see the organization; `organization.rename`: change its name; "
                                    + "`members.view`: see the members and their roles; `members.manage`: invite members, "
                                    + "cancel invitations, change roles and remove members; `ownership.manage`: grant the "
                                    + "owner role, or change or remove an owner; `accounts.view`: see the chart of accounts "
                                    + "and the currencies; `accounts.manage`: create, rename, close and reopen the "
                                    + "organization's own accounts; `wallets.view`: see wallets and their holders; "
                                    + "`wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a "
                                    + "merchant's identity document whole on the withholding summary; `entries.view`: see "
                                    + "journal entries and balances; `entries.record`: record manual journal entries and "
                                    + "reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release "
                                    + "holds; `payments.view`: see incoming payments, their entries and their returns; "
                                    + "`payments.return`: return an incoming payment to its payer; `payments.refund`: refund "
                                    + "part or all of an incoming payment to its payer; `payouts.view`: see payouts, their "
                                    + "batches and files, and the bank accounts wallets are paid out to; `payouts.request`: "
                                    + "request and cancel payouts, and add and deactivate those bank accounts; "
                                    + "`payout.batches.close`: close the payout batch before its scheduled cutoff and download "
                                    + "batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and "
                                    + "cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its "
                                    + "VAT, the withholding rules, the release schedule, the withholding agent's details, "
                                    + "merchants' exceptions and their withholding summaries; `pricing.manage`: change the "
                                    + "fee and its VAT, the withholding rules, the release schedule, the withholding agent's "
                                    + "details and merchants' exceptions; `webhooks.view`: see webhook destinations, never "
                                    + "their secrets, and their deliveries with every attempt; `webhooks.manage`: create, "
                                    + "pause, resume and disable webhook destinations, rotate their secrets and resend "
                                    + "deliveries; `events.view`: see the system's health; `reconciliation.view`: see the "
                                    + "reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: "
                                    + "propose the adjusting entry of a difference, withdraw one's own proposal, and read the "
                                    + "rail's mailbox now; `reconciliation.approve`: approve or reject another member's "
                                    + "proposed adjustment, which records its entry when approved; `tokens.view`: see the "
                                    + "organization's API tokens; `tokens.manage`: create and revoke API tokens; "
                                    + "`security.view`: read the security trail; `reports.view`: see and download the reports: "
                                    + "statements, the trial balance and merchants' settlements; `seals.view`: see the "
                                    + "ledger's seals; `seals.manage`: seal waiting entries now and verify the chain of "
                                    + "seals; `invariants.view`: see the invariants' results and their failures; "
                                    + "`invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard.")
            List<Permission> permissions,

            @Schema(description = "When the organization was created.")
            Instant createdAt) {

        static OrganizationResponse of(OrganizationMembershipView view) {
            return of(view, RolePermissions.of(view.role()));
        }

        static OrganizationResponse of(OrganizationMembershipView view, Set<Permission> permissions) {
            return new OrganizationResponse(
                    view.organizationId(), view.name(), view.role(), List.copyOf(permissions), view.createdAt());
        }
    }

    public record MeResponse(
            @Schema(description = "The signed-in person.") UserResponse user,

            @Schema(
                    description = "The organizations the person belongs to, by name, each with their role and the "
                            + "permissions it grants; empty when they belong to none.")
            List<OrganizationResponse> organizations) {

        static MeResponse of(MeView view) {
            return new MeResponse(
                    new UserResponse(view.userId(), view.email(), view.displayName()),
                    view.organizations().stream().map(OrganizationResponse::of).toList());
        }
    }

    public record MemberResponse(
            @Schema(description = "The member's user identifier.")
            UUID userId,

            @Schema(description = "The member's e-mail address, trimmed and in lower case.")
            String email,

            @Schema(description = "The member's name, as given at registration, without the spaces around it.")
            String displayName,

            @Schema(
                    description = "The member's role in the organization. "
                            + "`owner`: every permission; `admin`: every permission but `ownership.manage`; "
                            + "`operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, "
                            + "`payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every "
                            + "permission ending in `.view` but `personal.data.view`, `tokens.view` and "
                            + "`security.view`.")
            Role role,

            @Schema(
                    description = "When the person became a member: when they created the organization, or when "
                            + "their invitation became a membership.")
            Instant joinedAt) {

        static MemberResponse of(MemberView view) {
            return new MemberResponse(view.userId(), view.email(), view.displayName(), view.role(), view.joinedAt());
        }
    }

    /**
     * An open invitation to the organization (ADR 156): the address invited, the role it will hold, who invited it and
     * when. It becomes a membership when the person with that address registers, signs in or asks who they are.
     */
    public record InvitationResponse(
            @Schema(description = "The invitation's identifier.")
            UUID id,

            @Schema(description = "The e-mail address invited, trimmed and in lower case.")
            String email,

            @Schema(
                    description = "The role the person will hold once the invitation becomes a membership. "
                            + "`owner`: every permission; `admin`: every permission but `ownership.manage`; "
                            + "`operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, "
                            + "`payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every "
                            + "permission ending in `.view` but `personal.data.view`, `tokens.view` and "
                            + "`security.view`.")
            Role role,

            @Schema(description = "The user identifier of the person who created the invitation.")
            UUID invitedBy,

            @Schema(description = "When the invitation was created.")
            Instant invitedAt) {

        static InvitationResponse of(InvitationView view) {
            return new InvitationResponse(view.id(), view.email(), view.role(), view.invitedBy(), view.invitedAt());
        }
    }

    /**
     * An API token, never with its secret except in the answer that created it ({@code secret}, shown that once and
     * left out of every repetition of that answer, ADR 86). {@code prefix} is the secret's first characters.
     * {@code status} is active, expired or revoked; {@code lastUsedAt} is written at most once a minute.
     */
    public record TokenResponse(
            @Schema(description = "The API token's identifier.")
            UUID id,

            @Schema(description = "The token's name, unique among the organization's tokens that are not revoked.")
            String name,

            @Schema(
                    description = "The secret's first 12 characters, `plt_` and 8 more, which tell tokens apart "
                            + "without the secret.")
            String prefix,

            @Schema(
                    description =
                            "The permissions the token may use, as codes; what it does is also bounded by its "
                                    + "creator's role now. The codes come in the order listed here. "
                                    + "`organization.view`: see the organization; `organization.rename`: change its name; "
                                    + "`members.view`: see the members and their roles; `accounts.view`: see the chart of "
                                    + "accounts and the currencies; `accounts.manage`: create, rename, close and reopen the "
                                    + "organization's own accounts; `wallets.view`: see wallets and their holders; "
                                    + "`wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a "
                                    + "merchant's identity document whole on the withholding summary; `entries.view`: see "
                                    + "journal entries and balances; `entries.record`: record manual journal entries and "
                                    + "reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release "
                                    + "holds; `payments.view`: see incoming payments, their entries and their returns; "
                                    + "`payments.return`: return an incoming payment to its payer; `payments.refund`: refund "
                                    + "part or all of an incoming payment to its payer; `payouts.view`: see payouts, their "
                                    + "batches and files, and the bank accounts wallets are paid out to; `payouts.request`: "
                                    + "request and cancel payouts, and add and deactivate those bank accounts; "
                                    + "`payout.batches.close`: close the payout batch before its scheduled cutoff and download "
                                    + "batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and "
                                    + "cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its "
                                    + "VAT, the withholding rules, the release schedule, the withholding agent's details, "
                                    + "merchants' exceptions and their withholding summaries; `pricing.manage`: change the "
                                    + "fee and its VAT, the withholding rules, the release schedule, the withholding agent's "
                                    + "details and merchants' exceptions; `webhooks.view`: see webhook destinations, never "
                                    + "their secrets, and their deliveries with every attempt; `webhooks.manage`: create, "
                                    + "pause, resume and disable webhook destinations, rotate their secrets and resend "
                                    + "deliveries; `events.view`: see the system's health; `reconciliation.view`: see the "
                                    + "reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: "
                                    + "propose the adjusting entry of a difference, withdraw one's own proposal, and read the "
                                    + "rail's mailbox now; `reports.view`: see and download the reports: statements, the "
                                    + "trial balance and merchants' settlements; `seals.view`: see the ledger's seals; "
                                    + "`seals.manage`: seal waiting entries now and verify the chain of seals; "
                                    + "`invariants.view`: see the invariants' results and their failures; "
                                    + "`invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard.")
            List<String> scopes,

            @Schema(
                    description = "Where the token stands when the answer is made. `revoked`: it no longer works, "
                            + "for good; `expired`: its expiry has come, so it no longer works; `active`: neither "
                            + "revoked nor expired.",
                    allowableValues = {"revoked", "expired", "active"})
            String status,

            @Schema(description = "The user identifier of the person who created the token.")
            UUID createdBy,

            @Schema(
                    description = "The kind of actor `createdBy` is. `person`: a person signed in with a session; "
                            + "`token`: an API token of the organization; `system`: the system itself, for what no "
                            + "person or token does. Only a person creates a token, so it is always `person`.")
            ActorKind createdByKind,

            @Schema(description = "When the API token was created.")
            Instant createdAt,

            @Schema(description = "When the token expires; null when it never expires.")
            Instant expiresAt,

            @Schema(
                    description = "When a request last authenticated with the token, written at most once a minute "
                            + "with the server's defaults; null until its first use.")
            Instant lastUsedAt,

            @Schema(description = "When the token was revoked; null while it is not.")
            Instant revokedAt,

            @Schema(
                    description = "The user identifier of the person who revoked the token, or who removed its "
                            + "creator from the organization; null while it is not revoked.")
            UUID revokedBy,

            @Schema(
                    description = "The kind of actor `revokedBy` is; null while the token is not revoked. `person`: "
                            + "a person signed in with a session; `token`: an API token of the organization; "
                            + "`system`: the system itself, for what no person or token does. Only a person revokes a "
                            + "token, so it is `person` when set.")
            ActorKind revokedByKind,

            @Schema(
                    description = "The secret a request sends as `Authorization: Bearer <secret>`: `plt_` and 43 "
                            + "URL-safe Base64 characters. Only in the answer that creates the token; every other answer "
                            + "leaves it out, even a repeat of that answer for a retry with the same "
                            + "Idempotency-Key.")
            @JsonInclude(JsonInclude.Include.NON_NULL)
            String secret) {

        static TokenResponse of(ApiTokenView token, Instant now, String secret) {
            return new TokenResponse(
                    token.id(),
                    token.name(),
                    token.prefix(),
                    token.scopes(),
                    token.status(now),
                    token.createdBy(),
                    Actors.kindOf(token.createdBy()),
                    token.createdAt(),
                    token.expiresAt(),
                    token.lastUsedAt(),
                    token.revokedAt(),
                    token.revokedBy(),
                    Actors.kindOf(token.revokedBy()),
                    secret);
        }

        TokenResponse withoutSecret() {
            return new TokenResponse(
                    id,
                    name,
                    prefix,
                    scopes,
                    status,
                    createdBy,
                    createdByKind,
                    createdAt,
                    expiresAt,
                    lastUsedAt,
                    revokedAt,
                    revokedBy,
                    revokedByKind,
                    null);
        }
    }

    /** The scopes a token may be given: every permission but those only a person holds, listed apart. */
    public record TokenScopesResponse(
            @Schema(
                    description =
                            "The permissions an API token may be given, the same whatever the caller's role, "
                                    + "in the order listed here. "
                                    + "`organization.view`: see the organization; `organization.rename`: change its name; "
                                    + "`members.view`: see the members and their roles; `accounts.view`: see the chart of "
                                    + "accounts and the currencies; `accounts.manage`: create, rename, close and reopen the "
                                    + "organization's own accounts; `wallets.view`: see wallets and their holders; "
                                    + "`wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a "
                                    + "merchant's identity document whole on the withholding summary; `entries.view`: see "
                                    + "journal entries and balances; `entries.record`: record manual journal entries and "
                                    + "reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release "
                                    + "holds; `payments.view`: see incoming payments, their entries and their returns; "
                                    + "`payments.return`: return an incoming payment to its payer; `payments.refund`: refund "
                                    + "part or all of an incoming payment to its payer; `payouts.view`: see payouts, their "
                                    + "batches and files, and the bank accounts wallets are paid out to; `payouts.request`: "
                                    + "request and cancel payouts, and add and deactivate those bank accounts; "
                                    + "`payout.batches.close`: close the payout batch before its scheduled cutoff and download "
                                    + "batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and "
                                    + "cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its "
                                    + "VAT, the withholding rules, the release schedule, the withholding agent's details, "
                                    + "merchants' exceptions and their withholding summaries; `pricing.manage`: change the "
                                    + "fee and its VAT, the withholding rules, the release schedule, the withholding agent's "
                                    + "details and merchants' exceptions; `webhooks.view`: see webhook destinations, never "
                                    + "their secrets, and their deliveries with every attempt; `webhooks.manage`: create, "
                                    + "pause, resume and disable webhook destinations, rotate their secrets and resend "
                                    + "deliveries; `events.view`: see the system's health; `reconciliation.view`: see the "
                                    + "reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: "
                                    + "propose the adjusting entry of a difference, withdraw one's own proposal, and read the "
                                    + "rail's mailbox now; `reports.view`: see and download the reports: statements, the "
                                    + "trial balance and merchants' settlements; `seals.view`: see the ledger's seals; "
                                    + "`seals.manage`: seal waiting entries now and verify the chain of seals; "
                                    + "`invariants.view`: see the invariants' results and their failures; "
                                    + "`invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard.")
            List<Permission> grantable,

            @Schema(
                    description = "The permissions only a person holds, which no API token is ever given, in the "
                            + "order listed here. "
                            + "`members.manage`: invite members, cancel invitations, change roles and remove members; "
                            + "`ownership.manage`: grant the owner role, or change or remove an owner; "
                            + "`reconciliation.approve`: approve or reject another member's proposed adjustment, "
                            + "which records its entry when approved; `tokens.view`: see the organization's API "
                            + "tokens; `tokens.manage`: create and revoke API tokens; `security.view`: read the "
                            + "security trail.")
            List<Permission> peopleOnly) {}
}
