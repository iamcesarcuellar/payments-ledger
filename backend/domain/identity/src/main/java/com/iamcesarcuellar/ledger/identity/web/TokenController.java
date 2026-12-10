package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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
    @Operation(
            summary = "Lists the organization's API tokens",
            description = "Answers every API token of the organization, newest first, revoked and "
                    + "expired ones included, each with its scopes, status and last use. The answer "
                    + "never holds a secret.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.TOKENS_VIEW)
    public ItemsResponse<TokenResponse> list(ActiveOrganization active) {
        return new ItemsResponse<>(tokens.list(active).stream()
                .map(token -> TokenResponse.of(token, clock.instant(), null))
                .toList());
    }

    /** The permissions a token may be given, and those only a person holds. */
    @Operation(
            summary = "Lists the scopes a token may have and the permissions only a person holds",
            description = "Answers two lists: the permissions an API token may be given, and those only "
                    + "a person holds, which no token is ever given. Both lists are the same whatever "
                    + "the caller's role; to give a token a scope, its creator's role must also grant "
                    + "it.")
    @ApiProblems({})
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
    @Operation(
            summary = "Creates an API token and shows its secret once",
            description = "Creates an API token of the organization with a name, scopes and an optional "
                    + "expiry. The token may do only what both its scopes and its creator's role allow; "
                    + "it stops working when it expires, when it is revoked, or when its creator is no "
                    + "longer a member. The secret is in this answer only: the server keeps its SHA-256 "
                    + "and its first 12 characters, never the secret. The security trail keeps the "
                    + "creation. Answers 201 with the token and its secret, and the token's address in "
                    + "the Location header.")
    @ApiProblems({"token-name-taken", "token-scope-not-held", "token-scope-people-only", "token-expiry-out-of-range"})
    @ApiResponse(
            responseCode = "201",
            description = "Created",
            useReturnTypeSchema = true,
            headers = @Header(name = "Location", description = "The path the created resource is read at."))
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

    @Operation(
            summary = "Gets an API token, without its secret",
            description = "Answers one API token of the organization, with its scopes, status and last "
                    + "use; never its secret.")
    @ApiProblems({"token-not-found"})
    @GetMapping("/{tokenId}")
    @RequiresPermission(Permission.TOKENS_VIEW)
    public TokenResponse get(
            ActiveOrganization active,
            @Parameter(description = "The API token's identifier.") @PathVariable UUID tokenId) {
        return TokenResponse.of(tokens.find(active, tokenId), clock.instant(), null);
    }

    /** Revokes the token for good: it stops working at once. Revoking it again answers it as it is. */
    @Operation(
            summary = "Revokes an API token for good",
            description = "Revokes the API token for good: it stops working at once, and no operation "
                    + "undoes it. Revoking a revoked token changes nothing. The security trail keeps "
                    + "each revocation. Answers the token.")
    @ApiProblems({"token-not-found"})
    @PostMapping("/{tokenId}/revoke")
    @RequiresPermission(Permission.TOKENS_MANAGE)
    public TokenResponse revoke(
            ActiveOrganization active,
            @Parameter(description = "The API token's identifier.") @PathVariable UUID tokenId) {
        return TokenResponse.of(tokens.revoke(active, tokenId), clock.instant(), null);
    }
}
