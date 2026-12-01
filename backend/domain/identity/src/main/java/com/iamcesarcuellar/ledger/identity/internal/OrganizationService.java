package com.iamcesarcuellar.ledger.identity.internal;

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

@Service
public class OrganizationService {

    private final OrganizationRepository organizations;
    private final MembershipRepository memberships;
    private final OrganizationFounder founder;
    private final Clock clock;

    public OrganizationService(
            OrganizationRepository organizations,
            MembershipRepository memberships,
            OrganizationFounder founder,
            Clock clock) {
        this.organizations = organizations;
        this.memberships = memberships;
        this.founder = founder;
        this.clock = clock;
    }

    /** The organizations the user belongs to, with the role they hold in each. */
    @Transactional(readOnly = true)
    public List<OrganizationMembershipView> listFor(UUID userId) {
        return memberships.findOrganizationsOf(userId);
    }

    /** The active organization with the caller's role in it; for an API token, the role its creator holds now. */
    @Transactional(readOnly = true)
    public OrganizationMembershipView describe(ActiveOrganization active) {
        active.require(Permission.ORGANIZATION_VIEW);
        OrganizationEntity organization =
                organizations.findById(active.organizationId()).orElseThrow(IdentityProblems::organizationNotFound);
        return new OrganizationMembershipView(
                organization.getId(), organization.getName(), active.role(), organization.getCreatedAt());
    }

    /** Any user may create an organization; they become its owner. */
    @Transactional
    public OrganizationMembershipView create(UUID userId, String name) {
        Instant now = clock.instant();
        OrganizationEntity organization = founder.found(name, userId, now);
        return new OrganizationMembershipView(organization.getId(), organization.getName(), Role.OWNER, now);
    }

    @Transactional
    public OrganizationMembershipView rename(ActiveOrganization active, String name) {
        active.require(Permission.ORGANIZATION_RENAME);
        OrganizationEntity organization = organizations
                .findByIdForUpdate(active.organizationId())
                .orElseThrow(IdentityProblems::organizationNotFound);
        organization.rename(name.strip(), clock.instant());
        return new OrganizationMembershipView(
                organization.getId(), organization.getName(), active.role(), organization.getCreatedAt());
    }
}
