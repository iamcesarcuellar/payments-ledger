package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.IdentityProblems;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.Role;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Invitations to an organization (ADR 156). An owner or an admin invites an e-mail address with a role; the answer is
 * the same whether or not anyone registered with that address, so inviting tells nothing about who is registered. The
 * invitation becomes a membership when the person with that address registers, signs in or asks who they are; until
 * then it can be cancelled.
 */
@Service
public class InvitationService {

    /** An open invitation, as its organization sees it. */
    public record InvitationView(UUID id, String email, Role role, UUID invitedBy, Instant invitedAt) {

        static InvitationView of(InvitationEntity invitation) {
            return new InvitationView(
                    invitation.getId(),
                    invitation.getEmail(),
                    invitation.getRole(),
                    invitation.getInvitedBy(),
                    invitation.getInvitedAt());
        }
    }

    private final InvitationRepository invitations;
    private final MembershipRepository memberships;
    private final OrganizationRepository organizations;
    private final UserRepository users;
    private final SecurityTrailService trail;
    private final Clock clock;

    public InvitationService(
            InvitationRepository invitations,
            MembershipRepository memberships,
            OrganizationRepository organizations,
            UserRepository users,
            SecurityTrailService trail,
            Clock clock) {
        this.invitations = invitations;
        this.memberships = memberships;
        this.organizations = organizations;
        this.users = users;
        this.trail = trail;
        this.clock = clock;
    }

    /** Invites the address with the role; refuses it when it belongs to a member or already has an open invitation. */
    @Transactional
    public InvitationView invite(ActiveOrganization active, String email, Role role) {
        active.require(Permission.MEMBERS_MANAGE);
        if (role == Role.OWNER) {
            active.require(Permission.OWNERSHIP_MANAGE);
        }
        lock(active);
        String address = Emails.normalize(email);
        boolean member = users.findByEmail(address)
                .flatMap(user -> memberships.findByOrganizationIdAndUserId(active.organizationId(), user.getId()))
                .isPresent();
        if (member) {
            throw IdentityProblems.alreadyAMember();
        }
        if (invitations.findOpen(active.organizationId(), address).isPresent()) {
            throw IdentityProblems.alreadyInvited();
        }
        InvitationEntity invitation = invitations.save(new InvitationEntity(
                Ids.newId(), active.organizationId(), address, role, active.actorId(), clock.instant()));
        trail.memberInvited(active, invitation.getId(), role);
        return InvitationView.of(invitation);
    }

    /** The organization's open invitations, newest first. */
    @Transactional(readOnly = true)
    public List<InvitationView> open(ActiveOrganization active) {
        active.require(Permission.MEMBERS_VIEW);
        return invitations.findOpen(active.organizationId()).stream()
                .map(InvitationView::of)
                .toList();
    }

    /** Cancels an open invitation; one to the owner role takes the right to manage ownership. */
    @Transactional
    public void cancel(ActiveOrganization active, UUID invitationId) {
        active.require(Permission.MEMBERS_MANAGE);
        lock(active);
        InvitationEntity invitation = invitations.findOpen(active.organizationId()).stream()
                .filter(candidate -> candidate.getId().equals(invitationId))
                .findFirst()
                .orElseThrow(IdentityProblems::invitationNotFound);
        if (invitation.getRole() == Role.OWNER) {
            active.require(Permission.OWNERSHIP_MANAGE);
        }
        invitation.cancel(clock.instant());
        trail.invitationCancelled(active, invitationId, invitation.getRole());
    }

    /**
     * Turns every open invitation of the user's address into a membership with the invited role. A membership that
     * already exists stays as it is, and its invitation counts as accepted.
     */
    @Transactional
    public void acceptAll(UUID userId) {
        UserEntity user = users.findById(userId).orElse(null);
        if (user == null) {
            return;
        }
        Instant now = clock.instant();
        for (InvitationEntity invitation : invitations.findOpenOfForUpdate(user.getEmail())) {
            if (memberships
                    .findByOrganizationIdAndUserId(invitation.getOrganizationId(), userId)
                    .isEmpty()) {
                memberships.save(new MembershipEntity(
                        Ids.newId(), invitation.getOrganizationId(), userId, invitation.getRole(), now));
            }
            invitation.accept(userId, now);
            trail.invitationAccepted(invitation.getOrganizationId(), userId, invitation.getId(), invitation.getRole());
        }
    }

    private void lock(ActiveOrganization active) {
        var _ = organizations
                .findByIdForUpdate(active.organizationId())
                .orElseThrow(IdentityProblems::organizationNotFound);
    }
}
