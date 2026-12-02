package com.iamcesarcuellar.ledger.identity;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Settings of the identity module, under {@code ledger.identity}. */
@ConfigurationProperties("ledger.identity")
public record IdentityProperties(
        @DefaultValue Session session,
        @DefaultValue Tokens tokens,
        @DefaultValue Passwords passwords,
        @DefaultValue SignIn signIn,
        @DefaultValue Registration registration,
        @DefaultValue RateLimits rateLimits) {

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
     * The session cookie and the CSRF cookie (ADR 158).
     *
     * @param name   name of the session cookie
     * @param secure the cookies travel over HTTPS only, under the {@code __Host-} prefix and the path {@code /}; switched
     *     off solely for the plain-HTTP local stack, where they keep their plain names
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

    /**
     * What a new password must be (ADR 157): long enough and not among the most common; no rule of composition.
     *
     * @param minLength    the fewest characters a password may have
     * @param maxLength    the most characters a password may have
     * @param hashesAtOnce how many password hashes may run at once; each takes 19 MiB while it runs
     */
    public record Passwords(
            @DefaultValue("15") int minLength,
            @DefaultValue("128") int maxLength,
            @DefaultValue("4") int hashesAtOnce) {}

    /**
     * Waits after failed sign-ins (ADR 155): per account and per origin, growing, never a permanent lock.
     *
     * @param accountFreeFailures failures of one account that cost no wait
     * @param originFreeFailures  failures from one address that cost no wait
     * @param firstWait           the wait after the first failure past the free ones; each further failure doubles it
     * @param longestWait         the longest a wait grows
     * @param forgetAfter         failures this old are forgotten
     */
    public record SignIn(
            @DefaultValue("5") int accountFreeFailures,
            @DefaultValue("20") int originFreeFailures,
            @DefaultValue("30s") Duration firstWait,
            @DefaultValue("15m") Duration longestWait,
            @DefaultValue("24h") Duration forgetAfter) {}

    /**
     * Registrations per origin (ADR 156): registering tells whether an address is taken, so it is limited.
     *
     * @param originFreeAttempts attempts from one address that cost no wait
     * @param firstWait          the wait after the first attempt past the free ones; each further one doubles it
     * @param longestWait        the longest a wait grows
     * @param forgetAfter        attempts this old are forgotten
     */
    public record Registration(
            @DefaultValue("10") int originFreeAttempts,
            @DefaultValue("1m") Duration firstWait,
            @DefaultValue("1h") Duration longestWait,
            @DefaultValue("24h") Duration forgetAfter) {}

    /**
     * Requests per credential and per origin (ADR 161), counted in each instance's memory. Each credential or origin
     * has a bucket that holds up to its capacity of requests and regains so many every second.
     *
     * @param sessionCapacity  requests one panel session may make at once
     * @param sessionPerSecond requests a panel session regains every second
     * @param tokenCapacity    requests one API token may make at once
     * @param tokenPerSecond   requests an API token regains every second
     * @param originCapacity   requests without a credential one address may make at once
     * @param originPerSecond  requests without a credential an address regains every second
     */
    public record RateLimits(
            @DefaultValue("300") int sessionCapacity,
            @DefaultValue("20") int sessionPerSecond,
            @DefaultValue("300") int tokenCapacity,
            @DefaultValue("20") int tokenPerSecond,
            @DefaultValue("60") int originCapacity,
            @DefaultValue("1") int originPerSecond) {}
}
