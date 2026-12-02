package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.identity.internal.MembershipService;
import com.iamcesarcuellar.ledger.identity.web.IdentityRequests.ChangeRoleRequest;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.ItemsResponse;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.MemberResponse;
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

    @GetMapping
    @RequiresPermission(Permission.MEMBERS_VIEW)
    public ItemsResponse<MemberResponse> list(ActiveOrganization active) {
        return new ItemsResponse<>(
                memberships.list(active).stream().map(MemberResponse::of).toList());
    }

    @PatchMapping("/{userId}")
    @RequiresPermission(value = Permission.MEMBERS_MANAGE, also = Permission.OWNERSHIP_MANAGE)
    public MemberResponse changeRole(
            ActiveOrganization active, @PathVariable UUID userId, @Valid @RequestBody ChangeRoleRequest body) {
        return MemberResponse.of(memberships.changeRole(active, userId, body.role()));
    }

    @DeleteMapping("/{userId}")
    @RequiresPermission(value = Permission.MEMBERS_MANAGE, also = Permission.OWNERSHIP_MANAGE)
    public ResponseEntity<Void> remove(ActiveOrganization active, @PathVariable UUID userId) {
        memberships.remove(active, userId);
        return ResponseEntity.noContent().build();
    }
}
