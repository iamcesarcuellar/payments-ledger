package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.identity.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** An invitation to an organization, by e-mail address (ADR 156). It ends accepted or cancelled, and stays as a record. */
@Entity
@Table(schema = "identity", name = "invitations")
public class InvitationEntity extends AssignedIdEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String email;

    @Convert(converter = RoleConverter.class)
    @Column(nullable = false, updatable = false)
    private Role role;

    @Column(name = "invited_by", nullable = false, updatable = false)
    private UUID invitedBy;

    @Column(name = "invited_at", nullable = false, updatable = false)
    private Instant invitedAt;

    @Column(name = "accepted_by")
    private UUID acceptedBy;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    protected InvitationEntity() {}

    InvitationEntity(UUID id, UUID organizationId, String email, Role role, UUID invitedBy, Instant invitedAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.email = email;
        this.role = role;
        this.invitedBy = invitedBy;
        this.invitedAt = invitedAt;
    }

    @Override
    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public String getEmail() {
        return email;
    }

    public Role getRole() {
        return role;
    }

    public UUID getInvitedBy() {
        return invitedBy;
    }

    public Instant getInvitedAt() {
        return invitedAt;
    }

    void accept(UUID userId, Instant now) {
        this.acceptedBy = userId;
        this.acceptedAt = now;
    }

    void cancel(Instant now) {
        this.cancelledAt = now;
    }
}
