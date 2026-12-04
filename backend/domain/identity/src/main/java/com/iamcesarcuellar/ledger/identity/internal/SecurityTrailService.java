package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.identity.SecurityTrail;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Writes and reads the security trail (ADR 181). Every write joins the transaction of the change it records, so a
 * change that rolls back leaves no row, and a write replayed under its idempotency key, which runs nothing, leaves none
 * again. The address is the client's as the API sees it: the panel's web server passes it on, and it is believed only
 * from the trusted proxies (ADR 155). A person's sign-ins, sign-outs, failures and waits are written once for each
 * organization the person belongs to at that moment, or once with none.
 */
@Service
public class SecurityTrailService implements SecurityTrail {

    /** A row of the trail, as an organization's owners and admins read it. */
    public record SecurityEventView(
            UUID id,
            SecurityEventKind kind,
            Instant occurredAt,
            UUID actorId,
            UUID userId,
            UUID subjectId,
            Role role,
            Role previousRole,
            Integer waitSeconds,
            String address) {}

    private record Row(
            SecurityEventKind kind,
            UUID organizationId,
            UUID actorId,
            UUID userId,
            UUID subjectId,
            Role role,
            Role previousRole,
            Integer waitSeconds) {}

    private static final String INSERT = """
            INSERT INTO identity.security_events
                (id, kind, organization_id, actor_id, user_id, subject_id, role, previous_role, wait_seconds, address)
            VALUES (:id, :kind, :organizationId, :actorId, :userId, :subjectId, :role, :previousRole, :waitSeconds,
                CAST(:address AS inet))""";
    private static final String PAGE = """
            SELECT id, kind, uuid_extract_timestamp(id) AS occurred_at, actor_id, user_id, subject_id, role,
                previous_role, wait_seconds, host(address) AS address
            FROM identity.security_events
            WHERE organization_id = :organizationId AND id < :before
            ORDER BY id DESC LIMIT :limit""";
    /** Above every identifier: the first page starts below it. */
    private static final UUID HIGHEST = new UUID(-1L, -1L);

    private final JdbcClient jdbc;

    public SecurityTrailService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A person signed in, after their password or their registration. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void signedIn(UUID userId) {
        ofPerson(SecurityEventKind.SIGNED_IN, userId, userId, null);
    }

    /**
     * A sign-in failed with the address typed, and the wait it imposed, if any. The address is not kept: the row names
     * the person whose address it is, when someone registered it, and otherwise no one.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void signInFailed(String email, Optional<Duration> wait) {
        UUID userId = jdbc.sql("SELECT id FROM identity.users WHERE email = :email")
                .param("email", Emails.normalize(email))
                .query(UUID.class)
                .optional()
                .orElse(null);
        ofPerson(SecurityEventKind.SIGN_IN_FAILED, null, userId, null);
        wait.ifPresent(imposed -> ofPerson(SecurityEventKind.SIGN_IN_WAIT_IMPOSED, null, userId, seconds(imposed)));
    }

    /** A registration imposed a wait on the address it came from; it is no one's. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void registrationWaitImposed(Duration wait) {
        write(new Row(SecurityEventKind.REGISTRATION_WAIT_IMPOSED, null, null, null, null, null, null, seconds(wait)));
    }

    /** A person signed out. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void signedOut(UUID userId) {
        ofPerson(SecurityEventKind.SIGNED_OUT, userId, userId, null);
    }

    /** A person changed their own password (ADR 205). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void passwordChanged(UUID userId) {
        ofPerson(SecurityEventKind.PASSWORD_CHANGED, userId, userId, null);
    }

    /**
     * A person signed in gave a current password that is not theirs, and the wait the failure imposed, if any: the
     * failures are counted as failed sign-ins are (ADR 155, 205).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void passwordChangeFailed(UUID userId, Optional<Duration> wait) {
        ofPerson(SecurityEventKind.PASSWORD_CHANGE_FAILED, userId, userId, null);
        wait.ifPresent(imposed -> ofPerson(SecurityEventKind.SIGN_IN_WAIT_IMPOSED, null, userId, seconds(imposed)));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void tokenCreated(ActiveOrganization active, UUID tokenId) {
        write(new Row(
                SecurityEventKind.TOKEN_CREATED,
                active.organizationId(),
                active.actorId(),
                null,
                tokenId,
                null,
                null,
                null));
    }

    /** A token revoked by {@code actorId}: a member, or whoever removed its creator. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void tokenRevoked(UUID organizationId, UUID actorId, UUID tokenId) {
        write(new Row(SecurityEventKind.TOKEN_REVOKED, organizationId, actorId, null, tokenId, null, null, null));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void memberInvited(ActiveOrganization active, UUID invitationId, Role role) {
        write(new Row(
                SecurityEventKind.MEMBER_INVITED,
                active.organizationId(),
                active.actorId(),
                null,
                invitationId,
                role,
                null,
                null));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void invitationCancelled(ActiveOrganization active, UUID invitationId, Role role) {
        write(new Row(
                SecurityEventKind.INVITATION_CANCELLED,
                active.organizationId(),
                active.actorId(),
                null,
                invitationId,
                role,
                null,
                null));
    }

    /** The person accepted the organization's invitation, and holds its role now. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void invitationAccepted(UUID organizationId, UUID userId, UUID invitationId, Role role) {
        write(new Row(
                SecurityEventKind.INVITATION_ACCEPTED, organizationId, userId, userId, invitationId, role, null, null));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void roleChanged(ActiveOrganization active, UUID userId, Role role, Role previous) {
        write(new Row(
                SecurityEventKind.ROLE_CHANGED,
                active.organizationId(),
                active.actorId(),
                userId,
                null,
                role,
                previous,
                null));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void memberRemoved(ActiveOrganization active, UUID userId, Role previous) {
        write(new Row(
                SecurityEventKind.MEMBER_REMOVED,
                active.organizationId(),
                active.actorId(),
                userId,
                null,
                null,
                previous,
                null));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void adjustmentDecided(ActiveOrganization active, UUID adjustmentId, boolean approved) {
        write(new Row(
                approved ? SecurityEventKind.ADJUSTMENT_APPROVED : SecurityEventKind.ADJUSTMENT_REJECTED,
                active.organizationId(),
                active.actorId(),
                null,
                adjustmentId,
                null,
                null,
                null));
    }

    /** The organization's trail, newest first, below the row {@code before} when given; owners and admins, in person. */
    @Transactional(readOnly = true)
    public List<SecurityEventView> page(ActiveOrganization active, UUID before, int limit) {
        active.require(Permission.SECURITY_VIEW);
        return jdbc.sql(PAGE)
                .param("organizationId", active.organizationId())
                .param("before", before == null ? HIGHEST : before)
                .param("limit", limit)
                .query(SecurityTrailService::view)
                .list();
    }

    private void ofPerson(SecurityEventKind kind, UUID actorId, UUID userId, Integer waitSeconds) {
        List<UUID> organizations = userId == null
                ? List.of()
                : jdbc.sql("SELECT organization_id FROM identity.memberships WHERE user_id = :userId")
                        .param("userId", userId)
                        .query(UUID.class)
                        .list();
        if (organizations.isEmpty()) {
            write(new Row(kind, null, actorId, userId, null, null, null, waitSeconds));
        }
        for (UUID organizationId : organizations) {
            write(new Row(kind, organizationId, actorId, userId, null, null, null, waitSeconds));
        }
    }

    private void write(Row row) {
        jdbc.sql(INSERT)
                .param("id", Ids.newId())
                .param("kind", row.kind().code())
                .param("organizationId", row.organizationId(), Types.OTHER)
                .param("actorId", row.actorId(), Types.OTHER)
                .param("userId", row.userId(), Types.OTHER)
                .param("subjectId", row.subjectId(), Types.OTHER)
                .param("role", row.role() == null ? null : row.role().code(), Types.VARCHAR)
                .param(
                        "previousRole",
                        row.previousRole() == null ? null : row.previousRole().code(),
                        Types.VARCHAR)
                .param("waitSeconds", row.waitSeconds(), Types.INTEGER)
                .param("address", address(), Types.VARCHAR)
                .update();
    }

    /** The address of the request being answered, as Tomcat resolved it from the trusted proxies; none outside one. */
    private static String address() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? attributes.getRequest().getRemoteAddr()
                : null;
    }

    /** Whole seconds, at least one: a wait shorter than a second is still a wait. */
    private static Integer seconds(Duration wait) {
        return (int) Math.max(1, Math.ceilDiv(wait.toMillis(), 1000));
    }

    private static SecurityEventView view(ResultSet rs, int row) throws SQLException {
        String role = rs.getString("role");
        String previousRole = rs.getString("previous_role");
        return new SecurityEventView(
                rs.getObject("id", UUID.class),
                SecurityEventKind.of(rs.getString("kind")),
                rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                rs.getObject("actor_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getObject("subject_id", UUID.class),
                role == null ? null : Role.fromCode(role),
                previousRole == null ? null : Role.fromCode(previousRole),
                rs.getObject("wait_seconds", Integer.class),
                rs.getString("address"));
    }
}
