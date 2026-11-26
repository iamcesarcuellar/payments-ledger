package com.iamcesarcuellar.ledger.identity.web;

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

    /** The signed-in user and every organization they belong to, with their role in each. */
    @GetMapping("/api/v1/me")
    public MeResponse me() {
        return MeResponse.of(me.describe(CurrentUser.require().userId()));
    }
}
