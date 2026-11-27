package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.identity.PersonOnly;
import com.iamcesarcuellar.ledger.identity.internal.MeService;
import com.iamcesarcuellar.ledger.identity.security.CurrentUser;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.MeResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MeController {

    private final MeService me;

    public MeController(MeService me) {
        this.me = me;
    }

    /** The signed-in person and every organization they belong to, with their role in each. Not for API tokens. */
    @GetMapping("/api/v1/me")
    @PersonOnly
    public MeResponse me() {
        return MeResponse.of(me.describe(CurrentUser.require().userId()));
    }
}
