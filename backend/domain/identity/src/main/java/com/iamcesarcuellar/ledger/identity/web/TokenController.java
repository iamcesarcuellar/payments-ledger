package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.identity.RolePermissions;
import com.iamcesarcuellar.ledger.identity.internal.ApiTokenService;
import com.iamcesarcuellar.ledger.identity.internal.IssuedToken;
import com.iamcesarcuellar.ledger.identity.web.IdentityRequests.CreateTokenRequest;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.ItemsResponse;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.TokenResponse;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.TokenScopesResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Clock;
import java.util.Arrays;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The API tokens of the active organization (ADR 101): created, listed, seen and revoked by an owner or an admin in
 * person, never by a token (ADR 102). A token is a bearer credential with scopes, of this product's own; its secret is
 * shown once, in the answer that creates it.
 */
@RestController
@RequestMapping("/api/v1/organization/tokens")
public class TokenController {

    private final ApiTokenService tokens;
    private final Idempotency idempotency;
    private final Clock clock;

    public TokenController(ApiTokenService tokens, Idempotency idempotency, Clock clock) {
        this.tokens = tokens;
        this.idempotency = idempotency;
        this.clock = clock;
    }

    /** Every token of the organization, newest first, with its scopes, status and last use; never a secret. */
    @GetMapping
    @RequiresPermission(Permission.TOKENS_VIEW)
    public ItemsResponse<TokenResponse> list(ActiveOrganization active) {
        return new ItemsResponse<>(tokens.list(active).stream()
                .map(token -> TokenResponse.of(token, clock.instant(), null))
                .toList());
    }

    /** The permissions a token may be given, and those only a person holds. */
    @GetMapping("/scopes")
    @RequiresPermission(Permission.TOKENS_VIEW)
    public TokenScopesResponse scopes(ActiveOrganization active) {
        active.require(Permission.TOKENS_VIEW);
        return new TokenScopesResponse(
                Arrays.stream(Permission.values())
                        .filter(permission -> !RolePermissions.isPeopleOnly(permission))
                        .toList(),
                RolePermissions.peopleOnly().stream().toList());
    }

    /**
     * Creates a token: 201 with its secret, shown this once. Accepts an Idempotency-Key; a repetition answers the same
     * token without the secret (ADR 86).
     */
    @PostMapping
    @RequiresPermission(Permission.TOKENS_MANAGE)
    public ResponseEntity<TokenResponse> create(
            ActiveOrganization active, IdempotencyKey idempotencyKey, @Valid @RequestBody CreateTokenRequest body) {
        return idempotency.execute(
                idempotencyKey,
                IdempotencyScope.organization(active.organizationId()),
                active.actorId(),
                () -> {
                    IssuedToken issued = tokens.create(active, body.name(), body.scopes(), body.expiresAt());
                    return ResponseEntity.created(URI.create("/api/v1/organization/tokens/"
                                    + issued.token().id()))
                            .body(TokenResponse.of(issued.token(), clock.instant(), issued.secret()));
                },
                TokenResponse::withoutSecret);
    }

    @GetMapping("/{tokenId}")
    @RequiresPermission(Permission.TOKENS_VIEW)
    public TokenResponse get(ActiveOrganization active, @PathVariable UUID tokenId) {
        return TokenResponse.of(tokens.find(active, tokenId), clock.instant(), null);
    }

    /** Revokes the token for good: it stops working at once. Revoking it again answers it as it is. */
    @PostMapping("/{tokenId}/revoke")
    @RequiresPermission(Permission.TOKENS_MANAGE)
    public TokenResponse revoke(ActiveOrganization active, @PathVariable UUID tokenId) {
        return TokenResponse.of(tokens.revoke(active, tokenId), clock.instant(), null);
    }
}
