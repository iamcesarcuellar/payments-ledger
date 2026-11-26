package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.identity.IdentityProblems;
import com.iamcesarcuellar.ledger.identity.Role;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registration creates the user, their first organization and their owner membership, atomically. */
@Service
public class RegistrationService {

    private final UserRepository users;
    private final OrganizationRepository organizations;
    private final MembershipRepository memberships;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public RegistrationService(UserRepository users, OrganizationRepository organizations,
            MembershipRepository memberships, PasswordEncoder passwordEncoder, Clock clock) {
        this.users = users;
        this.organizations = organizations;
        this.memberships = memberships;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Transactional
    public UUID register(String email, String displayName, String password, String organizationName) {
        String normalizedEmail = Emails.normalize(email);
        if (users.existsByEmail(normalizedEmail)) {
            throw IdentityProblems.emailAlreadyRegistered();
        }
        Instant now = clock.instant();
        UserEntity user = new UserEntity(Ids.newId(), normalizedEmail, displayName.strip(), passwordEncoder.encode(password), now);
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException raceWithAnotherRegistration) {
            throw IdentityProblems.emailAlreadyRegistered();
        }
        OrganizationEntity organization = new OrganizationEntity(Ids.newId(), organizationName.strip(), now);
        organizations.save(organization);
        memberships.save(new MembershipEntity(Ids.newId(), organization.getId(), user.getId(), Role.OWNER, now));
        return user.getId();
    }
}
