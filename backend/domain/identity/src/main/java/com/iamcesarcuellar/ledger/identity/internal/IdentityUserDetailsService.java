package com.iamcesarcuellar.ledger.identity.internal;

import java.time.Clock;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsPasswordService;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Looks users up by email for password verification, and stores re-encoded hashes when the encoder upgrades them. */
@Service
public class IdentityUserDetailsService implements UserDetailsService, UserDetailsPasswordService {

    private final UserRepository users;
    private final Clock clock;

    public IdentityUserDetailsService(UserRepository users, Clock clock) {
        this.users = users;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email) {
        return users.findByEmail(Emails.normalize(email))
                .map(user -> new IdentityUserDetails(user.getId(), user.getEmail(), user.getPasswordHash()))
                .orElseThrow(() -> new UsernameNotFoundException("No user with that email"));
    }

    @Override
    @Transactional
    public UserDetails updatePassword(UserDetails details, String newPasswordHash) {
        return users.findByEmail(Emails.normalize(details.getUsername()))
                .map(user -> {
                    user.changePasswordHash(newPasswordHash, clock.instant());
                    return (UserDetails) new IdentityUserDetails(user.getId(), user.getEmail(), newPasswordHash);
                })
                .orElse(details);
    }
}
