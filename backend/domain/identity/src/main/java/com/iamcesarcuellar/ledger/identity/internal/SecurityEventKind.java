package com.iamcesarcuellar.ledger.identity.internal;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;
import java.util.Locale;

/**
 * What a row of the security trail records (ADR 181). Its code is its name in lower case, as the API writes every
 * enumeration, and the one the table's check lists.
 */
public enum SecurityEventKind {
    /** A person signed in, a registration's first sign-in included. */
    SIGNED_IN,
    /** A sign-in failed: the password was wrong, or the address is nobody's. */
    SIGN_IN_FAILED,
    /** A failed sign-in imposed a wait on the account or on the address it came from (ADR 155). */
    SIGN_IN_WAIT_IMPOSED,
    /** A registration imposed a wait on the address it came from (ADR 156). */
    REGISTRATION_WAIT_IMPOSED,
    /** A person signed out. */
    SIGNED_OUT,
    /** A person changed their own password, giving the current one; their other sessions ended (ADR 205). */
    PASSWORD_CHANGED,
    /** A person signed in gave a current password that is not theirs, and their password did not change (ADR 205). */
    PASSWORD_CHANGE_FAILED,
    /** A member created an API token. */
    TOKEN_CREATED,
    /** An API token was revoked, by a member or with its creator's removal. */
    TOKEN_REVOKED,
    /** A member invited an address, with a role. */
    MEMBER_INVITED,
    /** A member cancelled an open invitation. */
    INVITATION_CANCELLED,
    /** A person accepted an invitation and became a member. */
    INVITATION_ACCEPTED,
    /** A member's role changed. */
    ROLE_CHANGED,
    /** A member was removed from the organization. */
    MEMBER_REMOVED,
    /** A person approved a proposed adjustment, which recorded its entry. */
    ADJUSTMENT_APPROVED,
    /** A person rejected a proposed adjustment. */
    ADJUSTMENT_REJECTED;

    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    static SecurityEventKind of(String code) {
        return Arrays.stream(values())
                .filter(kind -> kind.code().equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("A kind of security event the table does not list"));
    }
}
