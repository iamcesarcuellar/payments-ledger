package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.identity.OrganizationNames;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrganizationNameLookup implements OrganizationNames {

    private final OrganizationRepository organizations;

    public OrganizationNameLookup(OrganizationRepository organizations) {
        this.organizations = organizations;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> nameOf(UUID organizationId) {
        return organizations.findById(organizationId).map(OrganizationEntity::getName);
    }
}
