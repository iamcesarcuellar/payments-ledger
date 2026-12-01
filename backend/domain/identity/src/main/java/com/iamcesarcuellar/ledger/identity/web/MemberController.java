package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.identity.internal.MembershipService;
import com.iamcesarcuellar.ledger.identity.web.IdentityRequests.AddMemberRequest;
import com.iamcesarcuellar.ledger.identity.web.IdentityRequests.ChangeRoleRequest;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.ItemsResponse;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.MemberResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Members of the active organization. */
@RestController
@RequestMapping("/api/v1/organization/members")
public class MemberController {

    private final MembershipService memberships;
    private final Idempotency idempotency;

    public MemberController(MembershipService memberships, Idempotency idempotency) {
        this.memberships = memberships;
        this.idempotency = idempotency;
    }

    @GetMapping
    @RequiresPermission(Permission.MEMBERS_VIEW)
    public ItemsResponse<MemberResponse> list(ActiveOrganization active) {
        return new ItemsResponse<>(
                memberships.list(active).stream().map(MemberResponse::of).toList());
    }

    /**
     * Adds a user who has already registered, found by their email address. Accepts an
     * Idempotency-Key: a retry with the same key answers the first response again.
     */
    @PostMapping
    @RequiresPermission(value = Permission.MEMBERS_MANAGE, also = Permission.OWNERSHIP_MANAGE)
    public ResponseEntity<MemberResponse> add(
            ActiveOrganization active, IdempotencyKey idempotencyKey, @Valid @RequestBody AddMemberRequest body) {
        return idempotency.execute(
                idempotencyKey,
                IdempotencyScope.organization(active.organizationId()),
                active.actorId(),
                () -> ResponseEntity.status(HttpStatus.CREATED)
                        .body(MemberResponse.of(memberships.add(active, body.email(), body.role()))));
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
