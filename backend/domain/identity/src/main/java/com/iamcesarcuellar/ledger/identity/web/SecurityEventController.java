package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.identity.internal.SecurityTrailService;
import com.iamcesarcuellar.ledger.identity.internal.SecurityTrailService.SecurityEventView;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.SecurityEventPageResponse;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.SecurityEventResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The organization's security trail (ADR 181): who signed in or failed to, the waits imposed, sign-outs, tokens created
 * and revoked, invitations, changes of role, removals and the decisions on adjustments, with who, when and from where.
 * Read by owners and admins in person, never by a token; nothing here changes it.
 */
@RestController
@RequestMapping("/api/v1/organization/security-events")
public class SecurityEventController {

    private static final int MAX_LIMIT = 200;

    private final SecurityTrailService trail;

    public SecurityEventController(SecurityTrailService trail) {
        this.trail = trail;
    }

    /** The organization's security events, newest first, paged by cursor. */
    @Operation(
            summary = "Lists the organization's security events",
            description = "Answers the organization's security trail, newest first: sign-ins and their "
                    + "failures, the waits failures imposed, sign-outs, password changes and their "
                    + "failures, API tokens created and revoked, invitations, changes of role, removals "
                    + "and decisions on adjustments. An event about a person's own account appears in "
                    + "each organization they belong to at that moment. A failed sign-in with an "
                    + "e-mail address nobody registered, and a wait imposed on registrations, belong to no "
                    + "organization and never appear. No row of the trail ever changes or goes away.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.SECURITY_VIEW)
    public SecurityEventPageResponse list(
            ActiveOrganization active,
            @Parameter(description = "The `nextCursor` of the previous page; left out for the first page.")
                    @RequestParam(required = false)
                    String cursor,
            @Parameter(description = "The page size, from 1 to 200; 50 when left out.")
                    @RequestParam(defaultValue = "50")
                    int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        List<SecurityEventView> rows = trail.page(active, before(cursor), limit + 1);
        boolean more = rows.size() > limit;
        List<SecurityEventView> page = more ? rows.subList(0, limit) : rows;
        return new SecurityEventPageResponse(
                page.stream().map(SecurityEventResponse::of).toList(),
                more ? encode(page.getLast().id()) : null);
    }

    private static UUID before(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        byte[] bytes;
        try {
            bytes = Base64.getUrlDecoder().decode(cursor.strip());
        } catch (IllegalArgumentException malformed) {
            bytes = new byte[0];
        }
        if (bytes.length != 16) {
            throw CommonProblems.invalidParameter(
                    "cursor", "The cursor is not valid: pass the nextCursor of a previous page.");
        }
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        return new UUID(buffer.getLong(), buffer.getLong());
    }

    private static String encode(UUID id) {
        ByteBuffer bytes = ByteBuffer.allocate(16);
        bytes.putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.array());
    }
}
