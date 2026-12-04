package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.identity.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * Request bodies of the identity endpoints. A new password's own limits are the policy's (ADR 157); the 1,024
 * characters here only bound what a request may carry to the hash.
 */
public final class IdentityRequests {

    private IdentityRequests() {}

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 120) String displayName,
            @NotBlank @Size(max = 1024) String password,
            @NotBlank @Size(max = 120) String organizationName) {

        @Override
        public String toString() {
            return "RegisterRequest[email=" + email + "]";
        }
    }

    public record LoginRequest(
            @NotBlank @Size(max = 254) String email,
            @NotBlank @Size(max = 1024) String password) {

        @Override
        public String toString() {
            return "LoginRequest[email=" + email + "]";
        }
    }

    /** A signed-in person's own password: the one they have, and the one they choose (ADR 205). */
    public record ChangePasswordRequest(
            @NotBlank @Size(max = 1024) String currentPassword,
            @NotBlank @Size(max = 1024) String newPassword) {

        @Override
        public String toString() {
            return "ChangePasswordRequest[]";
        }
    }

    public record OrganizationNameRequest(
            @NotBlank @Size(max = 120) String name) {}

    /** An invitation to the organization: the address to invite and the role it will hold. */
    public record InviteRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotNull Role role) {}

    public record ChangeRoleRequest(@NotNull Role role) {}

    /**
     * A new API token: its name, its scopes (permission codes such as payments.view) and, optionally, when it expires;
     * without one it never does.
     */
    public record CreateTokenRequest(
            @NotBlank @Size(max = 80) String name,
            @Size(max = 64) List<String> scopes,
            Instant expiresAt) {}
}
