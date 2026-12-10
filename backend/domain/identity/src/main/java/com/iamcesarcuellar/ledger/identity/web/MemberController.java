package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.identity.internal.MembershipService;
import com.iamcesarcuellar.ledger.identity.web.IdentityRequests.ChangeRoleRequest;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.ItemsResponse;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.MemberResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Members of the active organization. A person joins through an invitation (ADR 156), never by being added directly:
 * adding a registered user by address would tell who is registered.
 */
@RestController
@RequestMapping("/api/v1/organization/members")
public class MemberController {

    private final MembershipService memberships;

    public MemberController(MembershipService memberships) {
        this.memberships = memberships;
    }

    @Operation(
            summary = "Lists the organization's members and their roles",
            description = "Answers the organization's members with their roles, in the order they "
                    + "joined, the earliest first, then by e-mail address.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.MEMBERS_VIEW)
    public ItemsResponse<MemberResponse> list(ActiveOrganization active) {
        return new ItemsResponse<>(
                memberships.list(active).stream().map(MemberResponse::of).toList());
    }

    @Operation(
            summary = "Changes a member's role",
            description = "Gives a member another role and answers the member. Giving the role they "
                    + "already hold changes nothing. The security trail keeps each change. The API "
                    + "tokens the member created keep their scopes, but from then on act within the "
                    + "new role.")
    @ApiProblems({"member-not-found", "last-owner"})
    @PatchMapping("/{userId}")
    @RequiresPermission(value = Permission.MEMBERS_MANAGE, also = Permission.OWNERSHIP_MANAGE)
    public MemberResponse changeRole(
            ActiveOrganization active,
            @Parameter(description = "The member's user identifier.") @PathVariable UUID userId,
            @Valid @RequestBody ChangeRoleRequest body) {
        return MemberResponse.of(memberships.changeRole(active, userId, body.role()));
    }

    @Operation(
            summary = "Removes a member from the organization",
            description = "Removes a member from the organization and revokes every API token they "
                    + "created in it. The security trail keeps the removal and each token revoked. "
                    + "The person's account stays, and so do their other memberships. Answers 204.")
    @ApiProblems({"member-not-found", "last-owner"})
    @ApiResponse(responseCode = "204", description = "No content")
    @DeleteMapping("/{userId}")
    @RequiresPermission(value = Permission.MEMBERS_MANAGE, also = Permission.OWNERSHIP_MANAGE)
    public ResponseEntity<Void> remove(
            ActiveOrganization active,
            @Parameter(description = "The member's user identifier.") @PathVariable UUID userId) {
        memberships.remove(active, userId);
        return ResponseEntity.noContent().build();
    }
}
