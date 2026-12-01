package com.iamcesarcuellar.ledger.identity.internal;

import java.util.UUID;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Who the caller is, and the organizations they can act on. */
@Service
public class MeService {

    private final UserRepository users;
    private final MembershipRepository memberships;

    public MeService(UserRepository users, MembershipRepository memberships) {
        this.users = users;
        this.memberships = memberships;
    }

    @Transactional(readOnly = true)
    public MeView describe(UUID userId) {
        UserEntity user = users.findById(userId)
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Sign in to continue."));
        return new MeView(
                user.getId(), user.getEmail(), user.getDisplayName(), memberships.findOrganizationsOf(userId));
    }
}
