package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.identity.PersonOnly;
import com.iamcesarcuellar.ledger.identity.internal.InvitationService;
import com.iamcesarcuellar.ledger.identity.internal.MeService;
import com.iamcesarcuellar.ledger.identity.security.CurrentUser;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.MeResponse;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MeController {

    private final MeService me;
    private final InvitationService invitations;

    public MeController(MeService me, InvitationService invitations) {
        this.me = me;
        this.invitations = invitations;
    }

    /**
     * The signed-in person and every organization they belong to, with their role in each. Not for API tokens. Their
     * open invitations become memberships first (ADR 156).
     */
    @GetMapping("/api/v1/me")
    @PersonOnly
    public MeResponse me() {
        UUID userId = CurrentUser.require().userId();
        invitations.acceptAll(userId);
        return MeResponse.of(me.describe(userId));
    }
}
