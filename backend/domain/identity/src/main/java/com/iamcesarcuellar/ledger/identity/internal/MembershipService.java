package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.IdentityProblems;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.Role;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Members of the active organization. Every change first locks the organization row, then checks
 * the rules: only owners and admins manage members, only owners touch the owner role, and the last
 * owner can be neither demoted nor removed.
 */
@Service
public class MembershipService {

    private final MembershipRepository memberships;
    private final OrganizationRepository organizations;
    private final UserRepository users;
    private final ApiTokenService tokens;
    private final Clock clock;

    public MembershipService(
            MembershipRepository memberships,
            OrganizationRepository organizations,
            UserRepository users,
            ApiTokenService tokens,
            Clock clock) {
        this.memberships = memberships;
        this.organizations = organizations;
        this.users = users;
        this.tokens = tokens;
        this.clock = clock;
    }

    /** The role the user holds in the organization, or nothing when they are not a member. */
    @Transactional(readOnly = true)
    public Optional<Role> roleOf(UUID organizationId, UUID userId) {
        return memberships.findByOrganizationIdAndUserId(organizationId, userId).map(MembershipEntity::getRole);
    }

    @Transactional(readOnly = true)
    public List<MemberView> list(ActiveOrganization active) {
        active.require(Permission.MEMBERS_VIEW);
        return memberships.findMembers(active.organizationId());
    }

    @Transactional
    public MemberView add(ActiveOrganization active, String email, Role role) {
        active.require(Permission.MEMBERS_MANAGE);
        if (role == Role.OWNER) {
            active.require(Permission.OWNERSHIP_MANAGE);
        }
        lock(active);
        UserEntity user = users.findByEmail(Emails.normalize(email)).orElseThrow(IdentityProblems::userNotRegistered);
        if (memberships
                .findByOrganizationIdAndUserId(active.organizationId(), user.getId())
                .isPresent()) {
            throw IdentityProblems.alreadyAMember();
        }
        Instant now = clock.instant();
        memberships.save(new MembershipEntity(Ids.newId(), active.organizationId(), user.getId(), role, now));
        return new MemberView(user.getId(), user.getEmail(), user.getDisplayName(), role, now);
    }

    @Transactional
    public MemberView changeRole(ActiveOrganization active, UUID userId, Role role) {
        active.require(Permission.MEMBERS_MANAGE);
        lock(active);
        MembershipEntity membership = find(active, userId);
        if (membership.getRole() != role) {
            if (membership.getRole() == Role.OWNER || role == Role.OWNER) {
                active.require(Permission.OWNERSHIP_MANAGE);
            }
            if (membership.getRole() == Role.OWNER && isLastOwner(active)) {
                throw IdentityProblems.lastOwner();
            }
            membership.changeRole(role, clock.instant());
        }
        return memberships.findMember(active.organizationId(), userId).orElseThrow(IdentityProblems::memberNotFound);
    }

    @Transactional
    public void remove(ActiveOrganization active, UUID userId) {
        active.require(Permission.MEMBERS_MANAGE);
        lock(active);
        MembershipEntity membership = find(active, userId);
        if (membership.getRole() == Role.OWNER) {
            active.require(Permission.OWNERSHIP_MANAGE);
            if (isLastOwner(active)) {
                throw IdentityProblems.lastOwner();
            }
        }
        memberships.delete(membership);
        // A token never does more than its creator, nor outlives their membership (ADR 101).
        tokens.revokeAllOf(active.organizationId(), userId, active.actorId());
    }

    private void lock(ActiveOrganization active) {
        var _ = organizations
                .findByIdForUpdate(active.organizationId())
                .orElseThrow(IdentityProblems::organizationNotFound);
    }

    private MembershipEntity find(ActiveOrganization active, UUID userId) {
        return memberships
                .findByOrganizationIdAndUserId(active.organizationId(), userId)
                .orElseThrow(IdentityProblems::memberNotFound);
    }

    private boolean isLastOwner(ActiveOrganization active) {
        return memberships.countByOrganizationIdAndRole(active.organizationId(), Role.OWNER) <= 1;
    }
}
