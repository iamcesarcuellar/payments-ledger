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
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Response bodies of the identity endpoints. Collections are wrapped so that paging can be added later. */
public final class IdentityResponses {

    private IdentityResponses() {}

    public record ItemsResponse<T>(List<T> items) {}

    /**
     * A row of the organization's security trail (ADR 181). {@code actorId} is who acted, of the kind {@code actorKind},
     * and is absent when nobody is known, as in a failed sign-in; {@code userId} is the person it concerns: who signed
     * in or failed to, whose role changed, who was removed; {@code subjectId} is the token, the invitation or the
     * adjustment; {@code role} is the role given and {@code previousRole} the one before; {@code waitSeconds} is the
     * wait a failure imposed; {@code address} is the client's address as the API saw it.
     */
    public record SecurityEventResponse(
            UUID id,
            SecurityEventKind kind,
            Instant occurredAt,
            UUID actorId,
            ActorKind actorKind,
            UUID userId,
            UUID subjectId,
            Role role,
            Role previousRole,
            Integer waitSeconds,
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

    /** A page of the security trail, newest first; {@code nextCursor} asks for the next one, and is absent at the end. */
    public record SecurityEventPageResponse(List<SecurityEventResponse> items, String nextCursor) {}

    /**
     * What the panel shows before anyone signs in (ADR 157, 160): the length a new password must have, and whether this
     * is a local stack, where the demo's sample accounts may exist.
     */
    public record AuthSettingsResponse(int passwordMinLength, int passwordMaxLength, boolean sampleAccounts) {}

    public record UserResponse(UUID id, String email, String displayName) {}

    /**
     * An organization as seen by the caller: their role in it and what they may do. For an API token, the role is its
     * creator's and the permissions are what the token may do: its scopes within that role.
     */
    public record OrganizationResponse(
            UUID id, String name, Role role, List<Permission> permissions, Instant createdAt) {

        static OrganizationResponse of(OrganizationMembershipView view) {
            return of(view, RolePermissions.of(view.role()));
        }

        static OrganizationResponse of(OrganizationMembershipView view, Set<Permission> permissions) {
            return new OrganizationResponse(
                    view.organizationId(), view.name(), view.role(), List.copyOf(permissions), view.createdAt());
        }
    }

    public record MeResponse(UserResponse user, List<OrganizationResponse> organizations) {

        static MeResponse of(MeView view) {
            return new MeResponse(
                    new UserResponse(view.userId(), view.email(), view.displayName()),
                    view.organizations().stream().map(OrganizationResponse::of).toList());
        }
    }

    public record MemberResponse(UUID userId, String email, String displayName, Role role, Instant joinedAt) {

        static MemberResponse of(MemberView view) {
            return new MemberResponse(view.userId(), view.email(), view.displayName(), view.role(), view.joinedAt());
        }
    }

    /**
     * An open invitation to the organization (ADR 156): the address invited, the role it will hold, who invited it and
     * when. It becomes a membership when the person with that address registers, signs in or asks who they are.
     */
    public record InvitationResponse(UUID id, String email, Role role, UUID invitedBy, Instant invitedAt) {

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
            UUID id,
            String name,
            String prefix,
            List<String> scopes,
            String status,
            UUID createdBy,
            ActorKind createdByKind,
            Instant createdAt,
            Instant expiresAt,
            Instant lastUsedAt,
            Instant revokedAt,
            UUID revokedBy,
            ActorKind revokedByKind,
            @JsonInclude(JsonInclude.Include.NON_NULL) String secret) {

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
    public record TokenScopesResponse(List<Permission> grantable, List<Permission> peopleOnly) {}
}
