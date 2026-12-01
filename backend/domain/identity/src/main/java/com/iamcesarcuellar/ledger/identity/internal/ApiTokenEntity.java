package com.iamcesarcuellar.ledger.identity.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** An API token. Only the SHA-256 of its secret and its first characters are stored; the secret itself never is. */
@Entity
@Table(schema = "identity", name = "api_tokens")
public class ApiTokenEntity extends AssignedIdEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "name", nullable = false, updatable = false)
    private String name;

    @Column(name = "secret_prefix", nullable = false, updatable = false)
    private String secretPrefix;

    @Column(name = "secret_hash", nullable = false, updatable = false)
    private byte[] secretHash;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "scopes", nullable = false, updatable = false, columnDefinition = "text[]")
    private String[] scopes;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", updatable = false)
    private Instant expiresAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoked_by")
    private UUID revokedBy;

    protected ApiTokenEntity() {}

    ApiTokenEntity(
            UUID id,
            UUID organizationId,
            String name,
            String secretPrefix,
            byte[] secretHash,
            String[] scopes,
            UUID createdBy,
            Instant createdAt,
            Instant expiresAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.name = name;
        this.secretPrefix = secretPrefix;
        this.secretHash = secretHash.clone();
        this.scopes = scopes.clone();
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    void revoke(UUID by, Instant at) {
        if (revokedAt == null) {
            revokedAt = at.isBefore(createdAt) ? createdAt : at;
            revokedBy = by;
        }
    }

    @Override
    public UUID getId() {
        return id;
    }

    ApiTokenView view() {
        return new ApiTokenView(
                id,
                organizationId,
                name,
                secretPrefix,
                java.util.List.of(scopes),
                createdBy,
                createdAt,
                expiresAt,
                lastUsedAt,
                revokedAt,
                revokedBy);
    }
}
