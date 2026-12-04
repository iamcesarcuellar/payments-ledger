package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.identity.IdentityProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Failed sign-ins per account and per origin, and registrations per origin, with the wait each one imposes (ADR 155,
 * 156). The count lives in the database, so every instance of the API sees the same one. Past a number of free
 * attempts, each one more imposes a wait that doubles up to a longest wait; attempts older than a period are forgotten,
 * and a successful sign-in forgets the account's. No account is ever locked for good, and an address that was never
 * registered is counted exactly like one that was.
 */
@Service
public class Attempts {

    /** What is counted. */
    public enum Kind {
        SIGN_IN_ACCOUNT("sign-in-account"),
        SIGN_IN_ORIGIN("sign-in-origin"),
        REGISTRATION_ORIGIN("registration-origin");

        private final String code;

        Kind(String code) {
            this.code = code;
        }
    }

    private final JdbcClient jdbc;
    private final IdentityProperties properties;
    private final SecurityTrailService trail;
    private final Clock clock;

    public Attempts(JdbcClient jdbc, IdentityProperties properties, SecurityTrailService trail, Clock clock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.trail = trail;
        this.clock = clock;
    }

    /** How long a sign-in with that e-mail address from that origin must still wait, if it must. */
    @Transactional(readOnly = true)
    public Optional<Duration> signInWait(String email, String origin) {
        return longest(waitOf(Kind.SIGN_IN_ACCOUNT, account(email)), waitOf(Kind.SIGN_IN_ORIGIN, origin(origin)));
    }

    /**
     * Counts a failed sign-in for the account and the origin, and keeps it in the security trail with the wait it
     * imposed (ADR 181); answers that wait, if any.
     */
    @Transactional
    public Optional<Duration> signInFailed(String email, String origin) {
        Optional<Duration> wait = failedPassword(email, origin);
        trail.signInFailed(email, wait);
        return wait;
    }

    /**
     * Counts a wrong current password, given by a person signed in who changes theirs (ADR 205), as a failed sign-in of
     * the account and the origin: guessing it from a session is guessing a password. The trail keeps it as a failed
     * change, with the wait it imposed; answers that wait, if any.
     */
    @Transactional
    public Optional<Duration> passwordChangeFailed(UUID userId, String email, String origin) {
        Optional<Duration> wait = failedPassword(email, origin);
        trail.passwordChangeFailed(userId, wait);
        return wait;
    }

    private Optional<Duration> failedPassword(String email, String origin) {
        IdentityProperties.SignIn rules = properties.signIn();
        Optional<Duration> account = count(
                Kind.SIGN_IN_ACCOUNT,
                account(email),
                rules.accountFreeFailures(),
                rules.firstWait(),
                rules.longestWait(),
                rules.forgetAfter());
        Optional<Duration> fromOrigin = count(
                Kind.SIGN_IN_ORIGIN,
                origin(origin),
                rules.originFreeFailures(),
                rules.firstWait(),
                rules.longestWait(),
                rules.forgetAfter());
        return longest(account, fromOrigin);
    }

    /** A successful sign-in forgets the account's failures; the origin's stay until they are old. */
    @Transactional
    public void signInSucceeded(String email) {
        jdbc.sql("DELETE FROM identity.attempts WHERE kind = :kind AND key_hash = :key")
                .param("kind", Kind.SIGN_IN_ACCOUNT.code)
                .param("key", account(email))
                .update();
    }

    /** How long a registration from that origin must still wait, if it must. */
    @Transactional(readOnly = true)
    public Optional<Duration> registrationWait(String origin) {
        return waitOf(Kind.REGISTRATION_ORIGIN, origin(origin));
    }

    /** Counts a registration attempt from the origin, whatever its outcome; a wait it imposes goes to the trail. */
    @Transactional
    public void registrationAttempted(String origin) {
        IdentityProperties.Registration rules = properties.registration();
        count(
                        Kind.REGISTRATION_ORIGIN,
                        origin(origin),
                        rules.originFreeAttempts(),
                        rules.firstWait(),
                        rules.longestWait(),
                        rules.forgetAfter())
                .ifPresent(trail::registrationWaitImposed);
    }

    private Optional<Duration> waitOf(Kind kind, byte[] key) {
        Instant now = clock.instant();
        return jdbc.sql("SELECT wait_until FROM identity.attempts WHERE kind = :kind AND key_hash = :key")
                .param("kind", kind.code)
                .param("key", key)
                .query(OffsetDateTime.class)
                .optional()
                .map(OffsetDateTime::toInstant)
                .filter(until -> until.isAfter(now))
                .map(until -> Duration.between(now, until));
    }

    private Optional<Duration> count(
            Kind kind, byte[] key, int free, Duration first, Duration longest, Duration forgetAfter) {
        Instant now = clock.instant();
        int attempts = jdbc.sql("""
                        INSERT INTO identity.attempts AS a (kind, key_hash, attempts, last_at, wait_until)
                        VALUES (:kind, :key, 1, :now, :now)
                        ON CONFLICT (kind, key_hash) DO UPDATE
                            SET attempts = CASE WHEN a.last_at < :forgetBefore THEN 1 ELSE a.attempts + 1 END,
                                last_at = :now
                        RETURNING attempts""")
                .param("kind", kind.code)
                .param("key", key)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .param("forgetBefore", now.minus(forgetAfter).atOffset(ZoneOffset.UTC))
                .query(Integer.class)
                .single();
        if (attempts <= free) {
            return Optional.empty();
        }
        Duration wait = waitFor(attempts - free, first, longest);
        jdbc.sql("""
                        UPDATE identity.attempts SET wait_until = greatest(wait_until, :until)
                        WHERE kind = :kind AND key_hash = :key""")
                .param("until", now.plus(wait).atOffset(ZoneOffset.UTC))
                .param("kind", kind.code)
                .param("key", key)
                .update();
        return Optional.of(wait);
    }

    /** The wait of the n-th attempt past the free ones: the first wait, doubled n - 1 times, up to the longest. */
    static Duration waitFor(int beyondFree, Duration first, Duration longest) {
        Duration wait = first;
        for (int step = 1; step < beyondFree && wait.compareTo(longest) < 0; step++) {
            wait = wait.multipliedBy(2);
        }
        return wait.compareTo(longest) > 0 ? longest : wait;
    }

    private static Optional<Duration> longest(Optional<Duration> one, Optional<Duration> other) {
        if (one.isEmpty()) {
            return other;
        }
        if (other.isEmpty()) {
            return one;
        }
        return Optional.of(one.get().compareTo(other.get()) >= 0 ? one.get() : other.get());
    }

    private static byte[] account(String email) {
        return sha256("account:" + Emails.normalize(email == null ? "" : email));
    }

    private static byte[] origin(String address) {
        return sha256("origin:" + (address == null ? "" : address.toLowerCase(Locale.ROOT)));
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is always available", impossible);
        }
    }
}
