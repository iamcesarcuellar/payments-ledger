package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.internal.OrganizationService;
import com.iamcesarcuellar.ledger.identity.security.CurrentUser;
import com.iamcesarcuellar.ledger.identity.web.IdentityRequests.OrganizationNameRequest;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.ItemsResponse;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.OrganizationResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /organizations} is the caller's list; {@code /organization} is the active one, chosen with
 * the Organization-Id header.
 */
@RestController
@RequestMapping("/api/v1")
public class OrganizationController {

    private final OrganizationService organizations;

    public OrganizationController(OrganizationService organizations) {
        this.organizations = organizations;
    }

    @GetMapping("/organizations")
    public ItemsResponse<OrganizationResponse> mine() {
        return new ItemsResponse<>(organizations.listFor(CurrentUser.require().userId()).stream()
                .map(OrganizationResponse::of).toList());
    }

    @PostMapping("/organizations")
    public ResponseEntity<OrganizationResponse> create(@Valid @RequestBody OrganizationNameRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(OrganizationResponse.of(organizations.create(CurrentUser.require().userId(), body.name())));
    }

    @GetMapping("/organization")
    public OrganizationResponse active(ActiveOrganization active) {
        return OrganizationResponse.of(organizations.describe(active));
    }

    @PatchMapping("/organization")
    public OrganizationResponse rename(ActiveOrganization active, @Valid @RequestBody OrganizationNameRequest body) {
        return OrganizationResponse.of(organizations.rename(active, body.name()));
    }
}
