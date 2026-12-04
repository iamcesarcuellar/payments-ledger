package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.common.database.DatabaseRefusals;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.identity.IdentityProblems;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registration creates the user, their first organization and their owner membership, atomically,
 * together with whatever other modules attach to a new organization (see {@link OrganizationFounder}).
 */
@Service
public class RegistrationService {

    /** The unique index of the users' addresses. */
    static final String EMAIL_KEY = "users_email_key";

    private final UserRepository users;
    private final OrganizationFounder founder;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public RegistrationService(
            UserRepository users, OrganizationFounder founder, PasswordEncoder passwordEncoder, Clock clock) {
        this.users = users;
        this.founder = founder;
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
        UserEntity user = new UserEntity(
                Ids.newId(), normalizedEmail, displayName.strip(), passwordEncoder.encode(password), now);
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException refused) {
            // Another registration of the same address, at the same time; any other refusal is not this case (ADR 206).
            if (DatabaseRefusals.by(refused, EMAIL_KEY)) {
                throw IdentityProblems.emailAlreadyRegistered();
            }
            throw refused;
        }
        founder.found(organizationName, user.getId(), now);
        return user.getId();
    }
}
