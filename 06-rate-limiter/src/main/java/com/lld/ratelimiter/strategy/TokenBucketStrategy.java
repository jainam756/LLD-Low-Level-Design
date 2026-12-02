package com.lld.ratelimiter.strategy;

import com.lld.ratelimiter.RateLimitStrategy;
import com.lld.ratelimiter.time.TimeSource;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Integer token bucket: capacity burst tokens, one new token per refillInterval.
 * Fractional time is retained while below capacity. Time spent completely full
 * earns no extra credit; the refill clock restarts when a full bucket is touched.
 */
public final class TokenBucketStrategy implements RateLimitStrategy {
    private final int capacity;
    private final long refillNanos;
    private final TimeSource clock;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    private static final class Bucket {
        int tokens;
        long lastRefillNanos;

        Bucket(int capacity, long createdAtNanos) {
            this.tokens = capacity; // new user can make an initial burst
            this.lastRefillNanos = createdAtNanos;
        }
    }

    public TokenBucketStrategy(int capacity, Duration refillInterval, TimeSource clock) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be positive");
        Objects.requireNonNull(refillInterval, "refillInterval");
        long nanos = refillInterval.toNanos();
        if (nanos <= 0) throw new IllegalArgumentException("refillInterval must be positive");
        this.capacity = capacity;
        this.refillNanos = nanos;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public boolean allowRequest(String userId) {
        Bucket bucket = buckets.computeIfAbsent(userId,
                ignored -> new Bucket(capacity, clock.nowNanos()));
        synchronized (bucket) {
            long now = clock.nowNanos();
            refill(bucket, now);
            if (bucket.tokens == 0) return false;
            bucket.tokens--;
            return true;
        }
    }

    private void refill(Bucket bucket, long now) {
        if (bucket.tokens == capacity) {
            bucket.lastRefillNanos = now; // no accumulated credits while full
            return;
        }
        long elapsed = now - bucket.lastRefillNanos;
        if (elapsed < refillNanos) return;

        long earned = elapsed / refillNanos;
        bucket.tokens = (int) Math.min((long) capacity, bucket.tokens + earned);
        if (bucket.tokens == capacity) {
            bucket.lastRefillNanos = now; // discard excess credit at capacity
        } else {
            bucket.lastRefillNanos += earned * refillNanos; // preserve remainder
        }
    }
}
