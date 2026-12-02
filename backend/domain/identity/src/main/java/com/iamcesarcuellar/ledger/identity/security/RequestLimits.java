package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.identity.IdentityProperties;
import java.time.Clock;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Requests per credential and per origin (ADR 161). Each panel session, each API token and each address without a
 * credential has a bucket of requests: it holds up to its capacity, regains so many every second, and a request that
 * finds it empty waits. The buckets live in this instance's memory: with several instances, each counts what reaches it,
 * so the limit a client meets grows with the instances behind the balancer. An idle bucket is full again and is
 * forgotten; past a number of buckets, new keys of a kind share one bucket, so the memory stays bounded.
 */
@Component
public class RequestLimits {

    /** What is counted: a panel session, an API token, or an address without a credential. */
    public enum Kind {
        SESSION,
        TOKEN,
        ORIGIN
    }

    /** The most credentials and addresses counted one by one; past it, new ones share one count of their kind. */
    public static final int MAX_BUCKETS = 100_000;

    private record Rule(int capacity, int perSecond) {

        Rule {
            if (capacity < 1 || perSecond < 1) {
                throw new IllegalArgumentException("A bucket holds and regains at least one request");
            }
        }
    }

    private static final class Bucket {

        private double available;
        private long updatedAt;

        Bucket(Rule rule, long now) {
            this.available = rule.capacity();
            this.updatedAt = now;
        }

        synchronized Optional<Duration> take(Rule rule, long now) {
            refill(rule, now);
            if (available >= 1) {
                available -= 1;
                return Optional.empty();
            }
            long millis = (long) Math.ceil((1 - available) * 1000.0 / rule.perSecond());
            return Optional.of(Duration.ofMillis(Math.max(1, millis)));
        }

        synchronized boolean full(Rule rule, long now) {
            refill(rule, now);
            return available >= rule.capacity();
        }

        private void refill(Rule rule, long now) {
            if (now > updatedAt) {
                available = Math.min(rule.capacity(), available + (now - updatedAt) * rule.perSecond() / 1000.0);
                updatedAt = now;
            }
        }
    }

    private final Map<Kind, Rule> rules = new EnumMap<>(Kind.class);
    private final Map<Kind, Bucket> overflow = new EnumMap<>(Kind.class);
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final Clock clock;

    public RequestLimits(IdentityProperties properties, Clock clock) {
        IdentityProperties.RateLimits limits = properties.rateLimits();
        rules.put(Kind.SESSION, new Rule(limits.sessionCapacity(), limits.sessionPerSecond()));
        rules.put(Kind.TOKEN, new Rule(limits.tokenCapacity(), limits.tokenPerSecond()));
        rules.put(Kind.ORIGIN, new Rule(limits.originCapacity(), limits.originPerSecond()));
        this.clock = clock;
        long now = clock.millis();
        rules.forEach((kind, rule) -> overflow.put(kind, new Bucket(rule, now)));
    }

    /** Takes one request from the bucket of that credential or origin; answers how long to wait when it is empty. */
    public Optional<Duration> take(Kind kind, String key) {
        Rule rule = rules.get(kind);
        long now = clock.millis();
        String id = kind.name() + ' ' + key;
        Bucket bucket = buckets.get(id);
        if (bucket == null) {
            if (buckets.size() >= MAX_BUCKETS) {
                forgetFull(now);
            }
            bucket = buckets.size() >= MAX_BUCKETS
                    ? overflow.get(kind)
                    : buckets.computeIfAbsent(id, _ -> new Bucket(rule, now));
        }
        return bucket.take(rule, now);
    }

    /** How many buckets are kept. */
    int size() {
        return buckets.size();
    }

    private void forgetFull(long now) {
        buckets.entrySet().removeIf(entry -> {
            Kind kind = Kind.valueOf(entry.getKey().substring(0, entry.getKey().indexOf(' ')));
            return entry.getValue().full(rules.get(kind), now);
        });
    }
}
