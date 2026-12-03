package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.identity.AuthenticatedUser;
import com.iamcesarcuellar.ledger.identity.IdentityProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Opens, resolves and revokes panel sessions. A session token is 256 random bits; the database keeps
 * only its SHA-256, so a copy of the table cannot be replayed as a cookie.
 */
@Service
public class SessionService {

    private static final int TOKEN_BYTES = 32;
    private static final Pattern TOKEN_FORMAT = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final Duration TOUCH_INTERVAL = Duration.ofMinutes(1);

    private final SecureRandom random = new SecureRandom();
    private final SessionRepository sessions;
    private final SecurityTrailService trail;
    private final Clock clock;
    private final IdentityProperties.Session settings;

    public SessionService(
            SessionRepository sessions, SecurityTrailService trail, Clock clock, IdentityProperties properties) {
        this.sessions = sessions;
        this.trail = trail;
        this.clock = clock;
        this.settings = properties.session();
    }

    /** Opens a session for a person who just signed in, and keeps the sign-in in the security trail (ADR 181). */
    @Transactional
    public IssuedSession open(UUID userId) {
        byte[] raw = new byte[TOKEN_BYTES];
        random.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        Instant now = clock.instant();
        SessionEntity session =
                new SessionEntity(Ids.newId(), hash(token), userId, now, now.plus(settings.absoluteTimeout()));
        sessions.save(session);
        trail.signedIn(userId);
        return new IssuedSession(session.getId(), token, session.getExpiresAt());
    }

    /** Returns the user behind a token, or nothing if the token is unknown, revoked, expired or idle too long. */
    @Transactional
    public Optional<AuthenticatedUser> resolve(String token) {
        if (token == null || !TOKEN_FORMAT.matcher(token).matches()) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        return sessions.findActiveByTokenHash(hash(token))
                .filter(session -> now.isBefore(session.expiresAt()))
                .filter(session -> now.isBefore(session.lastSeenAt().plus(settings.idleTimeout())))
                .map(session -> {
                    if (session.lastSeenAt().plus(TOUCH_INTERVAL).isBefore(now)) {
                        sessions.touch(session.sessionId(), now);
                    }
                    return new AuthenticatedUser(
                            session.userId(), session.email(), session.displayName(), session.sessionId());
                });
    }

    /** Ends a session; one a new sign-in replaces ends this way too, and the trail does not keep it. */
    @Transactional
    public void revoke(UUID sessionId) {
        sessions.revoke(sessionId, clock.instant());
    }

    /** Ends the person's session when they sign out, and keeps the sign-out in the trail, once. */
    @Transactional
    public void signOut(UUID sessionId, UUID userId) {
        if (sessions.revoke(sessionId, clock.instant()) > 0) {
            trail.signedOut(userId);
        }
    }

    static byte[] hash(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
