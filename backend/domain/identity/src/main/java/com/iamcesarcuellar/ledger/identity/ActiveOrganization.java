package com.iamcesarcuellar.ledger.identity;

import java.util.UUID;

/**
 * The single organization a request acts on, resolved before the handler runs: the caller is a
 * member, and {@code role} is the role they hold in it. Every query on organization data is scoped
 * to {@link #organizationId()}.
 */
public record ActiveOrganization(UUID organizationId, UUID userId, Role role) {

    public boolean can(Permission permission) {
        return RolePermissions.grants(role, permission);
    }

    /** Fails with a 403 problem unless the caller's role grants the permission. */
    public void require(Permission permission) {
        if (!can(permission)) {
            throw IdentityProblems.permissionDenied(permission);
        }
    }
}
