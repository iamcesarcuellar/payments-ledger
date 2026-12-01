package com.iamcesarcuellar.ledger.identity;

import com.iamcesarcuellar.ledger.common.ids.ActorKind;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * The single organization a request acts on, resolved before the handler runs. Every query on organization data is
 * scoped to {@link #organizationId()}. {@code actorId} is who records what the request does: the member's user, or the
 * API token's own identifier (ADR 103).
 *
 * <p>For a person, {@code role} is the role they hold and {@code scopes} is null. For an API token, {@code role} is the
 * role its creator holds now and {@code scopes} are the token's: the token may do what both grant, and never what only a
 * person does (ADR 101, 102).
 */
public record ActiveOrganization(UUID organizationId, UUID actorId, Role role, Set<Permission> scopes) {

    public ActiveOrganization {
        scopes = scopes == null ? null : Set.copyOf(scopes);
    }

    /** A member acting in person, with the role they hold. */
    public static ActiveOrganization person(UUID organizationId, UUID userId, Role role) {
        return new ActiveOrganization(organizationId, userId, role, null);
    }

    /** An API token of the organization, bounded by its scopes and by its creator's role now. */
    public static ActiveOrganization token(
            UUID organizationId, UUID tokenId, Role creatorRole, Set<Permission> scopes) {
        return new ActiveOrganization(organizationId, tokenId, creatorRole, scopes);
    }

    public boolean isToken() {
        return scopes != null;
    }

    public ActorKind actorKind() {
        return isToken() ? ActorKind.TOKEN : ActorKind.PERSON;
    }

    public boolean can(Permission permission) {
        if (!RolePermissions.grants(role, permission)) {
            return false;
        }
        return scopes == null || (scopes.contains(permission) && !RolePermissions.isPeopleOnly(permission));
    }

    /** Everything the caller may do here, in declaration order. */
    public Set<Permission> permissions() {
        Set<Permission> granted = EnumSet.noneOf(Permission.class);
        for (Permission permission : Permission.values()) {
            if (can(permission)) {
                granted.add(permission);
            }
        }
        return granted;
    }

    /** Fails with a 403 problem unless the caller may do it; the problem says why. */
    public void require(Permission permission) {
        if (can(permission)) {
            return;
        }
        if (!isToken()) {
            throw IdentityProblems.permissionDenied(permission);
        }
        if (RolePermissions.isPeopleOnly(permission)) {
            throw IdentityProblems.permissionPeopleOnly(permission);
        }
        if (!scopes.contains(permission)) {
            throw IdentityProblems.scopeMissing(permission);
        }
        throw IdentityProblems.creatorLacksPermission(permission);
    }
}
