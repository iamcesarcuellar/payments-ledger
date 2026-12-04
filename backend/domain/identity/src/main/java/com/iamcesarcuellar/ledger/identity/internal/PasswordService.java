package com.iamcesarcuellar.ledger.identity.internal;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A signed-in person's own password (ADR 205): checked against the account's, then replaced in one transaction with the
 * end of every other session of theirs and the row of the security trail (ADR 181). Each hash is made outside any
 * transaction, since it takes its memory and its time (ADR 157). A forgotten password is not recovered here: there is no
 * recovery yet (ADR 185).
 */
@Service
public class PasswordService {

    private final UserRepository users;
    private final SessionRepository sessions;
    private final SecurityTrailService trail;
    private final PasswordEncoder encoder;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public PasswordService(
            UserRepository users,
            SessionRepository sessions,
            SecurityTrailService trail,
            PasswordEncoder encoder,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.users = users;
        this.sessions = sessions;
        this.trail = trail;
        this.encoder = encoder;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** Whether the password is the one the person's account has. */
    public boolean isCurrent(UUID userId, String password) {
        String hash = users.findById(userId).map(UserEntity::getPasswordHash).orElse(null);
        return hash != null && encoder.matches(password, hash);
    }

    /**
     * Replaces the person's password with the new one, which already met the policy, and ends every live session of
     * theirs but the one they changed it from; answers how many ended.
     */
    public int change(UUID userId, UUID keptSessionId, String newPassword) {
        String hash = encoder.encode(newPassword);
        Integer ended = transactions.execute(status -> {
            Instant now = clock.instant();
            users.findById(userId).orElseThrow().changePasswordHash(hash, now);
            int revoked = sessions.revokeOthers(userId, keptSessionId, now);
            trail.passwordChanged(userId);
            return revoked;
        });
        return ended == null ? 0 : ended;
    }
}
