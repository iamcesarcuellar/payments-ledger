package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.identity.RolePermissions;
import com.iamcesarcuellar.ledger.identity.internal.MeView;
import com.iamcesarcuellar.ledger.identity.internal.MemberView;
import com.iamcesarcuellar.ledger.identity.internal.OrganizationMembershipView;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Response bodies of the identity endpoints. Collections are wrapped so that paging can be added later. */
public final class IdentityResponses {

    private IdentityResponses() {
    }

    public record ItemsResponse<T>(List<T> items) {
    }

    public record UserResponse(UUID id, String email, String displayName) {
    }

    /** An organization as seen by the caller: their role in it and what that role allows. */
    public record OrganizationResponse(UUID id, String name, Role role, List<Permission> permissions, Instant createdAt) {

        static OrganizationResponse of(OrganizationMembershipView view) {
            return new OrganizationResponse(view.organizationId(), view.name(), view.role(),
                    List.copyOf(RolePermissions.of(view.role())), view.createdAt());
        }
    }

    public record MeResponse(UserResponse user, List<OrganizationResponse> organizations) {

        static MeResponse of(MeView view) {
            return new MeResponse(
                    new UserResponse(view.userId(), view.email(), view.displayName()),
                    view.organizations().stream().map(OrganizationResponse::of).toList());
        }
    }

    public record MemberResponse(UUID userId, String email, String displayName, Role role, Instant joinedAt) {

        static MemberResponse of(MemberView view) {
            return new MemberResponse(view.userId(), view.email(), view.displayName(), view.role(), view.joinedAt());
        }
    }
}
