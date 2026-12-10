package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.common.database.DatabaseRefusals;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.problem.InvalidField;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.AuthenticatedToken;
import com.iamcesarcuellar.ledger.identity.IdentityProblems;
import com.iamcesarcuellar.ledger.identity.IdentityProperties;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.identity.RolePermissions;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creates, lists, revokes and authenticates API tokens (ADR 101). A secret is {@value #PREFIX} and 32 random bytes in
 * URL-safe Base64; the database keeps only its SHA-256 and its first characters. A request is resolved by that SHA-256:
 * the token must exist, not be revoked nor expired, and its creator must still be a member, whose role bounds what the
 * token may do. Its last use is written at most once per interval (in memory first, then with a conditional update), so
 * a busy token does not write on every request. Neither the secret nor the header is ever logged.
 */
@Service
public class ApiTokenService {

    /** The recognizable start of every secret of this product. */
    public static final String PREFIX = "plt_";

    private static final Logger log = LoggerFactory.getLogger(ApiTokenService.class);
    private static final int SECRET_BYTES = 32;
    private static final int SHOWN_CHARACTERS = 8;
    private static final Pattern SECRET_FORMAT = Pattern.compile("plt_[A-Za-z0-9_-]{43}");
    private static final Duration MIN_LIFETIME = Duration.ofMinutes(1);
    private static final int MAX_SCOPES = 64;
    /** The unique index of the names of an organization's live tokens. */
    static final String LIVE_NAME_KEY = "api_tokens_live_name_key";

    private final SecureRandom random = new SecureRandom();
    private final ApiTokenRepository tokens;
    private final MembershipRepository memberships;
    private final JdbcClient jdbc;
    private final SecurityTrailService trail;
    private final TransactionTemplate touches;
    private final MeterRegistry meters;
    private final Clock clock;
    private final IdentityProperties.Tokens settings;
    private final ConcurrentHashMap<UUID, Instant> lastTouched = new ConcurrentHashMap<>();

    public ApiTokenService(
            ApiTokenRepository tokens,
            MembershipRepository memberships,
            JdbcClient jdbc,
            SecurityTrailService trail,
            PlatformTransactionManager transactionManager,
            MeterRegistry meters,
            Clock clock,
            IdentityProperties properties) {
        this.tokens = tokens;
        this.memberships = memberships;
        this.jdbc = jdbc;
        this.trail = trail;
        this.touches = new TransactionTemplate(transactionManager);
        this.touches.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        this.meters = meters;
        this.clock = clock;
        this.settings = properties.tokens();
    }

    @Transactional(readOnly = true)
    public List<ApiTokenView> list(ActiveOrganization active) {
        active.require(Permission.TOKENS_VIEW);
        return tokens.findByOrganizationIdOrderByCreatedAtDescIdDesc(active.organizationId()).stream()
                .map(ApiTokenEntity::view)
                .toList();
    }

    @Transactional(readOnly = true)
    public ApiTokenView find(ActiveOrganization active, UUID tokenId) {
        active.require(Permission.TOKENS_VIEW);
        return tokens.findByIdAndOrganizationId(tokenId, active.organizationId())
                .map(ApiTokenEntity::view)
                .orElseThrow(IdentityProblems::tokenNotFound);
    }

    /**
     * Creates a token of the active organization: a person with tokens.manage gives it a name, scopes they hold
     * themselves and that a token may hold, and an optional expiry. The answer carries the secret, this once.
     */
    @Transactional
    public IssuedToken create(ActiveOrganization active, String name, List<String> requestedScopes, Instant expiresAt) {
        active.require(Permission.TOKENS_MANAGE);
        Set<Permission> scopes = scopes(requestedScopes);
        // First what the creator does not hold: nobody gives what they do not have; then what only a person holds.
        List<Permission> notHeld =
                scopes.stream().filter(scope -> !active.can(scope)).toList();
        if (!notHeld.isEmpty()) {
            count("ledger.identity.tokens.refused", "not_held");
            throw IdentityProblems.tokenScopeNotHeld(notHeld);
        }
        List<Permission> peopleOnly =
                scopes.stream().filter(RolePermissions::isPeopleOnly).toList();
        if (!peopleOnly.isEmpty()) {
            count("ledger.identity.tokens.refused", "people_only");
            throw IdentityProblems.tokenScopePeopleOnly(peopleOnly);
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        Instant expiry = expiresAt == null ? null : expiresAt.truncatedTo(ChronoUnit.MILLIS);
        if (expiry != null
                && (expiry.isBefore(now.plus(MIN_LIFETIME)) || expiry.isAfter(now.plus(settings.maxLifetime())))) {
            throw IdentityProblems.tokenExpiryOutOfRange(MIN_LIFETIME, settings.maxLifetime());
        }
        String text = name.strip();
        if (tokens.existsByOrganizationIdAndNameAndRevokedAtIsNull(active.organizationId(), text)) {
            throw IdentityProblems.tokenNameTaken(text);
        }
        byte[] raw = new byte[SECRET_BYTES];
        random.nextBytes(raw);
        String secret = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        ApiTokenEntity token = new ApiTokenEntity(
                Actors.newTokenId(),
                active.organizationId(),
                text,
                secret.substring(0, PREFIX.length() + SHOWN_CHARACTERS),
                hash(secret),
                scopes.stream().map(Permission::code).toArray(String[]::new),
                active.actorId(),
                now,
                expiry);
        try {
            tokens.saveAndFlush(token);
        } catch (DataIntegrityViolationException refused) {
            // Another live token took the name at the same time; any other refusal is not this case (ADR 206).
            if (DatabaseRefusals.by(refused, LIVE_NAME_KEY)) {
                throw IdentityProblems.tokenNameTaken(text);
            }
            throw refused;
        }
        trail.tokenCreated(active, token.getId());
        count("ledger.identity.tokens.created", null);
        log.info(
                "API token {} created in organization {} with scopes {}",
                token.getId(),
                active.organizationId(),
                String.join(" ", token.view().scopes()));
        return new IssuedToken(token.view(), secret);
    }

    /** Revokes a token for good. Revoking a revoked token changes nothing and answers it as it is. */
    @Transactional
    public ApiTokenView revoke(ActiveOrganization active, UUID tokenId) {
        active.require(Permission.TOKENS_MANAGE);
        ApiTokenEntity token =
                tokens.lock(tokenId, active.organizationId()).orElseThrow(IdentityProblems::tokenNotFound);
        if (token.view().revokedAt() == null) {
            token.revoke(active.actorId(), clock.instant().truncatedTo(ChronoUnit.MILLIS));
            tokens.flush();
            trail.tokenRevoked(active.organizationId(), active.actorId(), tokenId);
            count("ledger.identity.tokens.revoked", "by_member");
            lastTouched.remove(tokenId);
        }
        return token.view();
    }

    /**
     * Revokes every token a member created, when the member leaves the organization: a token never outlives that. Each
     * one revoked goes to the security trail, by whoever removed the member.
     */
    @Transactional
    public int revokeAllOf(UUID organizationId, UUID creatorId, UUID revokedBy) {
        List<UUID> revoked = jdbc.sql("""
                        UPDATE identity.api_tokens SET revoked_at = :now, revoked_by = :revokedBy
                        WHERE organization_id = :organizationId AND created_by = :creatorId AND revoked_at IS NULL
                        RETURNING id""")
                .param("now", clock.instant().truncatedTo(ChronoUnit.MILLIS).atOffset(ZoneOffset.UTC))
                .param("revokedBy", revokedBy)
                .param("organizationId", organizationId)
                .param("creatorId", creatorId)
                .query(UUID.class)
                .list();
        for (UUID tokenId : revoked) {
            trail.tokenRevoked(organizationId, revokedBy, tokenId);
            count("ledger.identity.tokens.revoked", "creator_removed");
            lastTouched.remove(tokenId);
        }
        return revoked.size();
    }

    /**
     * The token behind a secret, or nothing when it is malformed, unknown, revoked, expired, or its creator is no longer
     * a member; each reason is counted, none is told to the caller. Two short reads, and now and then the last use in a
     * transaction of its own: nothing here waits for anything of the money path.
     */
    public Optional<AuthenticatedToken> authenticate(String secret) {
        if (secret == null || !SECRET_FORMAT.matcher(secret).matches()) {
            return rejected("malformed");
        }
        Optional<ApiTokenEntity> found = tokens.findBySecretHash(hash(secret));
        if (found.isEmpty()) {
            return rejected("unknown");
        }
        ApiTokenView token = found.get().view();
        Instant now = clock.instant();
        if (token.revokedAt() != null) {
            return rejected("revoked");
        }
        if (token.expiresAt() != null && !now.isBefore(token.expiresAt())) {
            return rejected("expired");
        }
        Optional<Role> creatorRole = memberships
                .findByOrganizationIdAndUserId(token.organizationId(), token.createdBy())
                .map(MembershipEntity::getRole);
        if (creatorRole.isEmpty()) {
            return rejected("creator_removed");
        }
        Set<Permission> scopes = EnumSet.noneOf(Permission.class);
        token.scopes().forEach(code -> Permission.find(code).ifPresent(scopes::add));
        touch(token.id(), now);
        return Optional.of(new AuthenticatedToken(
                token.id(), token.organizationId(), token.name(), token.createdBy(), creatorRole.get(), scopes));
    }

    /** Writes the last use when the last one written is older than the interval: in memory first, then in the database. */
    private void touch(UUID tokenId, Instant now) {
        Duration interval = settings.touchInterval();
        Instant previous = lastTouched.get(tokenId);
        if (previous != null && previous.plus(interval).isAfter(now)) {
            return;
        }
        boolean mine = previous == null
                ? lastTouched.putIfAbsent(tokenId, now) == null
                : lastTouched.replace(tokenId, previous, now);
        if (!mine) {
            return;
        }
        Instant at = now.truncatedTo(ChronoUnit.MILLIS);
        touches.executeWithoutResult(status -> tokens.touch(tokenId, at, at.minus(interval)));
    }

    private Set<Permission> scopes(List<String> requested) {
        if (requested == null || requested.isEmpty()) {
            throw CommonProblems.invalidRequest(
                    List.of(new InvalidField("#/scopes", "NotEmpty", "A token has at least one scope.")));
        }
        if (requested.size() > MAX_SCOPES) {
            throw CommonProblems.invalidRequest(
                    List.of(new InvalidField("#/scopes", "Size", "A token has at most " + MAX_SCOPES + " scopes.")));
        }
        Set<Permission> scopes = EnumSet.noneOf(Permission.class);
        List<InvalidField> unknown = new ArrayList<>();
        for (int index = 0; index < requested.size(); index++) {
            String code = requested.get(index);
            Optional<Permission> permission = Permission.find(code);
            if (permission.isEmpty()) {
                unknown.add(new InvalidField(
                        "#/scopes/" + index,
                        "Known",
                        "Not a permission of this product: " + (code == null ? "null" : code) + "."));
            } else {
                scopes.add(permission.get());
            }
        }
        if (!unknown.isEmpty()) {
            throw CommonProblems.invalidRequest(unknown);
        }
        return scopes;
    }

    private Optional<AuthenticatedToken> rejected(String reason) {
        count("ledger.identity.tokens.rejected", reason);
        return Optional.empty();
    }

    private void count(String name, String reason) {
        Counter.Builder counter = Counter.builder(name)
                .description(
                        switch (name) {
                            case "ledger.identity.tokens.created" -> "API tokens created";
                            case "ledger.identity.tokens.revoked" ->
                                "API tokens revoked, by reason: by_member or creator_removed";
                            case "ledger.identity.tokens.refused" ->
                                "API tokens refused at creation, by reason: people_only or not_held";
                            default ->
                                "Requests whose API token was refused, by reason: malformed, unknown, revoked, expired or "
                                        + "creator_removed (the caller is told none of them)";
                        });
        if (reason != null) {
            counter.tag("reason", reason);
        }
        counter.register(meters).increment();
    }

    static byte[] hash(String secret) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
