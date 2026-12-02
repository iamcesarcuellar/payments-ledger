package com.iamcesarcuellar.ledger.common.idempotency;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs a write at most once per idempotency key. The key, the request's fingerprint and the response
 * are written in the same transaction as the write's effect: either all of them remain or none does,
 * so a request that fails leaves nothing behind and may simply be sent again.
 *
 * <ul>
 *   <li>A new key executes the action, stores its response and answers it.</li>
 *   <li>The same key with the same request answers the stored response again, byte for byte, with
 *       {@value IdempotencyKey#REPLAYED_HEADER}: true, and executes nothing.</li>
 *   <li>The same key with another request (another caller, operation or body) answers 422
 *       idempotency-key-reused and executes nothing.</li>
 *   <li>Two identical requests at once: the second waits for the first to finish, then answers as a
 *       replay, or executes if the first failed.</li>
 * </ul>
 *
 * Only the status, the Location header and the JSON body are kept. Both the first answer and the
 * replays carry exactly those bytes; the handler's declared type documents their schema. The one
 * exception is an answer that carries a secret shown once (a webhook's): its body is kept, and
 * replayed, without the secret (ADR 86).
 */
public class Idempotency {

    private final IdempotencyStore store;
    private final TransactionTemplate transactions;
    private final JsonMapper mapper;
    private final MeterRegistry meters;
    private final Clock clock;
    private final Duration keyLifetime;

    public Idempotency(
            IdempotencyStore store,
            PlatformTransactionManager transactionManager,
            JsonMapper mapper,
            MeterRegistry meters,
            Clock clock,
            Duration keyLifetime) {
        this.store = store;
        this.transactions = new TransactionTemplate(transactionManager);
        this.mapper = mapper;
        this.meters = meters;
        this.clock = clock;
        this.keyLifetime = keyLifetime;
    }

    private enum Outcome {
        EXECUTED,
        REPLAYED,
        REFUSED
    }

    private record Result<T>(ResponseEntity<T> response, Outcome outcome) {}

    /**
     * Executes {@code action} under the key, or answers what it answered the first time. Without a key
     * the action simply runs. The action runs inside the transaction opened here, which the services it
     * calls join.
     */
    public <T> ResponseEntity<T> execute(
            IdempotencyKey key, IdempotencyScope scope, UUID callerId, Supplier<ResponseEntity<T>> action) {
        return execute(key, scope, callerId, action, null);
    }

    /**
     * As {@link #execute(IdempotencyKey, IdempotencyScope, UUID, Supplier)}, but what is kept under the key, and answered
     * on every replay, is {@code kept} applied to the first answer's body: an answer that carries a secret to be shown
     * once keeps it out of the store, and its replays answer without it (ADR 86). The first answer is the action's own.
     */
    public <T> ResponseEntity<T> execute(
            IdempotencyKey key,
            IdempotencyScope scope,
            UUID callerId,
            Supplier<ResponseEntity<T>> action,
            java.util.function.UnaryOperator<T> kept) {
        if (!key.isPresent()) {
            return action.get();
        }
        HttpServletRequest request = currentRequest();
        String route = request.getMethod() + " " + routeOf(request);
        byte[] fingerprint = Fingerprints.of(mapper, callerId, request.getMethod(), request.getRequestURI(), (byte[])
                request.getAttribute(IdempotentBodyCapture.ATTRIBUTE));
        Result<T> result;
        try {
            result = transactions.execute(status -> run(key, scope, route, fingerprint, action, kept));
        } catch (RuntimeException failure) {
            if (failure instanceof ApiProblem problem && IdempotencyProblems.KEY_REUSED.equals(problem.slug())) {
                count(route, Outcome.REFUSED);
            }
            throw failure;
        }
        count(route, result.outcome());
        return result.response();
    }

    /**
     * The stored answer of an earlier request with this key, without claiming the key. For writes whose effect
     * waits for an outside system between two transactions of their own (a return, a payment key): they ask here
     * first, so that a retry never calls the outside system again for an operation that is done, and they store
     * their answer with {@link #execute} in the transaction that completes the effect. The same key with another
     * request is 422 idempotency-key-reused, as in execute. Nothing is returned without a key, for a key not used
     * yet, or for one whose first request is still running (its transaction has not committed).
     */
    public <T> Optional<ResponseEntity<T>> replay(IdempotencyKey key, IdempotencyScope scope, UUID callerId) {
        if (!key.isPresent()) {
            return Optional.empty();
        }
        HttpServletRequest request = currentRequest();
        String route = request.getMethod() + " " + routeOf(request);
        byte[] fingerprint = Fingerprints.of(mapper, callerId, request.getMethod(), request.getRequestURI(), (byte[])
                request.getAttribute(IdempotentBodyCapture.ATTRIBUTE));
        Optional<IdempotencyStore.StoredResponse> stored = store.findCompleted(scope, key.value(), clock.instant());
        if (stored.isEmpty()) {
            return Optional.empty();
        }
        if (!MessageDigest.isEqual(stored.get().fingerprint(), fingerprint)) {
            count(route, Outcome.REFUSED);
            throw IdempotencyProblems.keyReused();
        }
        count(route, Outcome.REPLAYED);
        return Optional.of(answer(
                stored.get().status(), stored.get().location(), stored.get().body(), true));
    }

    private <T> Result<T> run(
            IdempotencyKey key,
            IdempotencyScope scope,
            String route,
            byte[] fingerprint,
            Supplier<ResponseEntity<T>> action,
            java.util.function.UnaryOperator<T> kept) {
        Instant now = clock.instant();
        Optional<IdempotencyStore.StoredResponse> existing =
                store.claimOrFind(scope, key.value(), route, fingerprint, now, now.plus(keyLifetime));
        if (existing.isPresent()) {
            IdempotencyStore.StoredResponse stored = existing.get();
            if (!MessageDigest.isEqual(stored.fingerprint(), fingerprint)) {
                throw IdempotencyProblems.keyReused();
            }
            return new Result<>(answer(stored.status(), stored.location(), stored.body(), true), Outcome.REPLAYED);
        }
        ResponseEntity<T> response = action.get();
        if (!response.getStatusCode().is2xxSuccessful()) {
            throw new IllegalStateException(
                    "Idempotent actions report failures by throwing, never by answering " + response.getStatusCode());
        }
        byte[] body = response.getBody() == null ? null : mapper.writeValueAsBytes(response.getBody());
        byte[] stored = body == null || kept == null ? body : mapper.writeValueAsBytes(kept.apply(response.getBody()));
        URI location = response.getHeaders().getLocation();
        String locationText = location == null ? null : location.toString();
        store.complete(scope, key.value(), response.getStatusCode().value(), locationText, stored);
        return new Result<>(answer(response.getStatusCode().value(), locationText, body, false), Outcome.EXECUTED);
    }

    /** The stored bytes as the answer, both the first time and on every replay. */
    // Suppressed, and why (ADR 148): the body is the stored bytes of the first answer, whatever type the endpoint
    // declares; the cast only names that type for the endpoint's signature, and nothing reads the body as it.
    @SuppressWarnings("unchecked")
    private static <T> ResponseEntity<T> answer(int status, String location, byte[] body, boolean replayed) {
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(status);
        if (location != null) {
            builder.location(URI.create(location));
        }
        if (replayed) {
            builder.header(IdempotencyKey.REPLAYED_HEADER, "true");
        }
        ResponseEntity<?> response = body == null
                ? builder.build()
                : builder.contentType(MediaType.APPLICATION_JSON).body(body);
        return (ResponseEntity<T>) response;
    }

    private void count(String route, Outcome outcome) {
        Counter.builder("ledger.idempotency.requests")
                .description(
                        "Writes that carried an Idempotency-Key, by outcome: executed, replayed or refused (key reused)")
                .tag("route", route)
                .tag("outcome", outcome.name().toLowerCase(Locale.ROOT))
                .register(meters)
                .increment();
    }

    private static HttpServletRequest currentRequest() {
        if (RequestContextHolder.currentRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest();
        }
        throw new IllegalStateException("Idempotent writes run inside an HTTP request");
    }

    private static String routeOf(HttpServletRequest request) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return pattern == null ? request.getRequestURI() : pattern.toString();
    }
}
