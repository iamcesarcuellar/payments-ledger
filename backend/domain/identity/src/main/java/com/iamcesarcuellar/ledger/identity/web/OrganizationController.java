package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.PersonOnly;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.identity.internal.OrganizationService;
import com.iamcesarcuellar.ledger.identity.security.CurrentUser;
import com.iamcesarcuellar.ledger.identity.web.IdentityRequests.OrganizationNameRequest;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.ItemsResponse;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.OrganizationResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /organizations} is the signed-in person's list; {@code /organization} is the active one, chosen with
 * the Organization-Id header (an API token's own, which may leave the header out).
 */
@RestController
@RequestMapping("/api/v1")
public class OrganizationController {

    private final OrganizationService organizations;
    private final Idempotency idempotency;

    public OrganizationController(OrganizationService organizations, Idempotency idempotency) {
        this.organizations = organizations;
        this.idempotency = idempotency;
    }

    @GetMapping("/organizations")
    @PersonOnly
    public ItemsResponse<OrganizationResponse> mine() {
        return new ItemsResponse<>(organizations.listFor(CurrentUser.require().userId()).stream()
                .map(OrganizationResponse::of)
                .toList());
    }

    /** Accepts an Idempotency-Key, scoped to the caller: a retry with the same key answers the first response again. */
    @PostMapping("/organizations")
    @PersonOnly
    public ResponseEntity<OrganizationResponse> create(
            IdempotencyKey idempotencyKey, @Valid @RequestBody OrganizationNameRequest body) {
        UUID userId = CurrentUser.require().userId();
        return idempotency.execute(
                idempotencyKey,
                IdempotencyScope.user(userId),
                userId,
                () -> ResponseEntity.status(HttpStatus.CREATED)
                        .body(OrganizationResponse.of(organizations.create(userId, body.name()))));
    }

    /** The active organization, the caller's role in it and what the caller may do there. */
    @GetMapping("/organization")
    @RequiresPermission(Permission.ORGANIZATION_VIEW)
    public OrganizationResponse active(ActiveOrganization active) {
        return OrganizationResponse.of(organizations.describe(active), active.permissions());
    }

    @PatchMapping("/organization")
    @RequiresPermission(Permission.ORGANIZATION_RENAME)
    public OrganizationResponse rename(ActiveOrganization active, @Valid @RequestBody OrganizationNameRequest body) {
        return OrganizationResponse.of(organizations.rename(active, body.name()), active.permissions());
    }
}
