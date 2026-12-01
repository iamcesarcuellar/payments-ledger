package com.iamcesarcuellar.ledger.identity.internal;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ApiTokenRepository extends JpaRepository<ApiTokenEntity, UUID> {

    Optional<ApiTokenEntity> findBySecretHash(byte[] secretHash);

    Optional<ApiTokenEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from ApiTokenEntity t where t.id = :id and t.organizationId = :organizationId")
    Optional<ApiTokenEntity> lock(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    List<ApiTokenEntity> findByOrganizationIdOrderByCreatedAtDescIdDesc(UUID organizationId);

    boolean existsByOrganizationIdAndNameAndRevokedAtIsNull(UUID organizationId, String name);

    /** Writes the last use, unless a later one is already there. */
    @Modifying
    @Query("""
            update ApiTokenEntity t set t.lastUsedAt = :now
            where t.id = :id and (t.lastUsedAt is null or t.lastUsedAt < :before)""")
    int touch(@Param("id") UUID id, @Param("now") Instant now, @Param("before") Instant before);

    /** Revokes every token a member created in the organization that is not revoked yet. */
    @Modifying
    @Query("""
            update ApiTokenEntity t set t.revokedAt = :now, t.revokedBy = :by
            where t.organizationId = :organizationId and t.createdBy = :creator and t.revokedAt is null""")
    int revokeAllOf(
            @Param("organizationId") UUID organizationId,
            @Param("creator") UUID creator,
            @Param("by") UUID by,
            @Param("now") Instant now);
}
