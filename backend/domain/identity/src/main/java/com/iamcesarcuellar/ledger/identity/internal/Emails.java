package com.iamcesarcuellar.ledger.identity.internal;

import java.util.Locale;

/** Email addresses are compared and stored trimmed and in lowercase. */
public final class Emails {

    private Emails() {
    }

    public static String normalize(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }
}
