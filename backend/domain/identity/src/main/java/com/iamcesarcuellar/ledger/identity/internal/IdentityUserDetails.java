package com.iamcesarcuellar.ledger.identity.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * The view of a user that password verification needs. Authorities are empty on purpose: what a
 * user may do depends on the organization of each request, not on the user alone.
 */
public record IdentityUserDetails(UUID userId, String email, String passwordHash) implements UserDetails {

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of();
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public String toString() {
        return "IdentityUserDetails[userId=" + userId + "]";
    }
}
