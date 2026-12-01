package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.identity.OrganizationCreated;
import com.iamcesarcuellar.ledger.identity.Role;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The single place where organizations are born: the organization, its first owner, and the
 * {@link OrganizationCreated} fact that other modules answer inside the same transaction.
 */
@Component
public class OrganizationFounder {

    private final OrganizationRepository organizations;
    private final MembershipRepository memberships;
    private final ApplicationEventPublisher events;

    public OrganizationFounder(
            OrganizationRepository organizations, MembershipRepository memberships, ApplicationEventPublisher events) {
        this.organizations = organizations;
        this.memberships = memberships;
        this.events = events;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public OrganizationEntity found(String name, UUID ownerId, Instant now) {
        OrganizationEntity organization = new OrganizationEntity(Ids.newId(), name.strip(), now);
        organizations.save(organization);
        memberships.save(new MembershipEntity(Ids.newId(), organization.getId(), ownerId, Role.OWNER, now));
        // Listeners write with plain SQL on the same connection: the rows they refer to must be there.
        memberships.flush();
        events.publishEvent(new OrganizationCreated(organization.getId(), now));
        return organization;
    }
}
