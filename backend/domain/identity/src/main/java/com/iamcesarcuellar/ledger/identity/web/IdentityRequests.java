package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.identity.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** Request bodies of the identity endpoints. Passwords are capped at 72 characters, the bcrypt input limit. */
public final class IdentityRequests {

    private IdentityRequests() {}

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 120) String displayName,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @Size(max = 120) String organizationName) {

        @Override
        public String toString() {
            return "RegisterRequest[email=" + email + "]";
        }
    }

    public record LoginRequest(
            @NotBlank @Size(max = 254) String email,
            @NotBlank @Size(max = 72) String password) {

        @Override
        public String toString() {
            return "LoginRequest[email=" + email + "]";
        }
    }

    public record OrganizationNameRequest(
            @NotBlank @Size(max = 120) String name) {}

    public record AddMemberRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotNull Role role) {}

    public record ChangeRoleRequest(@NotNull Role role) {}

    /**
     * A new API token: its name, its scopes (permission codes such as payments.view) and, optionally, when it expires;
     * without one it never does.
     */
    public record CreateTokenRequest(
            @NotBlank @Size(max = 80) String name, List<String> scopes, Instant expiresAt) {}
}
