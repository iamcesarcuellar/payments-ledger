package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.identity.internal.InvitationService;
import com.iamcesarcuellar.ledger.identity.web.IdentityRequests.InviteRequest;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.InvitationResponse;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.ItemsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Invitations to the active organization (ADR 156). Inviting an address answers the same whether or not anyone has
 * registered with it; the invitation becomes a membership when that person registers, signs in or asks who they are.
 */
@RestController
@RequestMapping("/api/v1/organization/invitations")
public class InvitationController {

    private final InvitationService invitations;
    private final Idempotency idempotency;

    public InvitationController(InvitationService invitations, Idempotency idempotency) {
        this.invitations = invitations;
        this.idempotency = idempotency;
    }

    /** The open invitations, newest first. */
    @Operation(
            summary = "Lists the organization's open invitations",
            description = "Answers the organization's open invitations, those neither accepted nor "
                    + "cancelled, newest first.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.MEMBERS_VIEW)
    public ItemsResponse<InvitationResponse> list(ActiveOrganization active) {
        return new ItemsResponse<>(
                invitations.open(active).stream().map(InvitationResponse::of).toList());
    }

    /**
     * Invites an address with a role. Accepts an Idempotency-Key: a retry with the same key answers the first response
     * again.
     */
    @Operation(
            summary = "Invites an e-mail address to the organization with a role",
            description = "Invites an e-mail address to the organization with a role. The invitation "
                    + "becomes a membership when the person with that address registers, signs in or "
                    + "calls GET /api/v1/me; nothing is sent to the address. The answer is the same "
                    + "whether or not anyone registered with it. The security trail keeps the "
                    + "invitation. Answers 201 with the invitation.")
    @ApiProblems({"already-a-member", "already-invited"})
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @PostMapping
    @RequiresPermission(value = Permission.MEMBERS_MANAGE, also = Permission.OWNERSHIP_MANAGE)
    public ResponseEntity<InvitationResponse> invite(
            ActiveOrganization active, IdempotencyKey idempotencyKey, @Valid @RequestBody InviteRequest body) {
        return idempotency.execute(
                idempotencyKey,
                IdempotencyScope.organization(active.organizationId()),
                active.actorId(),
                () -> ResponseEntity.status(HttpStatus.CREATED)
                        .body(InvitationResponse.of(invitations.invite(active, body.email(), body.role()))));
    }

    /** Cancels an open invitation. */
    @Operation(
            summary = "Cancels an open invitation",
            description = "Cancels an open invitation, so that it never becomes a membership. The "
                    + "security trail keeps the cancellation. Answers 204.")
    @ApiProblems({"invitation-not-found"})
    @ApiResponse(responseCode = "204", description = "No content")
    @DeleteMapping("/{invitationId}")
    @RequiresPermission(value = Permission.MEMBERS_MANAGE, also = Permission.OWNERSHIP_MANAGE)
    public ResponseEntity<Void> cancel(
            ActiveOrganization active,
            @Parameter(description = "The invitation's identifier.") @PathVariable UUID invitationId) {
        invitations.cancel(active, invitationId);
        return ResponseEntity.noContent().build();
    }
}
