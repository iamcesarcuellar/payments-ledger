package com.iamcesarcuellar.ledger.identity;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Settings of the identity module, under {@code ledger.identity}. */
@ConfigurationProperties("ledger.identity")
public record IdentityProperties(
        @DefaultValue Session session, @DefaultValue Tokens tokens) {

    /**
     * Sign-in sessions.
     *
     * @param idleTimeout     a session unused for this long stops working
     * @param absoluteTimeout a session stops working this long after sign-in, used or not
     */
    public record Session(
            @DefaultValue("2h") Duration idleTimeout,
            @DefaultValue("12h") Duration absoluteTimeout,
            @DefaultValue Cookie cookie) {}

    /**
     * The session cookie.
     *
     * @param name   name of the session cookie
     * @param secure send the cookie over HTTPS only; switched off solely for the plain-HTTP local stack
     */
    public record Cookie(
            @DefaultValue("ledger_session") String name,
            @DefaultValue("true") boolean secure) {}

    /**
     * API tokens (ADR 101).
     *
     * @param maxLifetime   the latest expiry a token may be given; a token may also never expire
     * @param touchInterval a token's last use is written at most once per this interval, never on every request
     */
    public record Tokens(
            @DefaultValue("P366D") Duration maxLifetime,
            @DefaultValue("PT1M") Duration touchInterval) {}
}
