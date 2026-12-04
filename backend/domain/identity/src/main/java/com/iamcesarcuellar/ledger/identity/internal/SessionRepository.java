package com.iamcesarcuellar.ledger.identity.internal;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SessionRepository extends JpaRepository<SessionEntity, UUID> {

    @Query("""
            select new com.iamcesarcuellar.ledger.identity.internal.SessionView(
                s.id, s.userId, s.expiresAt, s.lastSeenAt, u.email, u.displayName)
            from SessionEntity s join UserEntity u on u.id = s.userId
            where s.tokenHash = :tokenHash and s.revokedAt is null""")
    Optional<SessionView> findActiveByTokenHash(@Param("tokenHash") byte[] tokenHash);

    @Modifying
    @Query("update SessionEntity s set s.lastSeenAt = :now where s.id = :id")
    int touch(@Param("id") UUID id, @Param("now") Instant now);

    @Modifying
    @Query("update SessionEntity s set s.revokedAt = :now where s.id = :id and s.revokedAt is null")
    int revoke(@Param("id") UUID id, @Param("now") Instant now);

    /** Ends every live session of the person but the one kept (ADR 205). */
    @Modifying
    @Query("""
            update SessionEntity s set s.revokedAt = :now
            where s.userId = :userId and s.id <> :kept and s.revokedAt is null""")
    int revokeOthers(@Param("userId") UUID userId, @Param("kept") UUID kept, @Param("now") Instant now);
}
