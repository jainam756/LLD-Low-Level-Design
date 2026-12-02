package com.lld.ratelimiter.strategy;

import com.lld.ratelimiter.RateLimitStrategy;
import com.lld.ratelimiter.time.TimeSource;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/** Exact rolling-window log of accepted request timestamps per user. */
public final class SlidingWindowLogStrategy implements RateLimitStrategy {
    private final int limit;
    private final long windowNanos;
    private final TimeSource clock;
    private final ConcurrentHashMap<String, Deque<Long>> accepted = new ConcurrentHashMap<>();

    public SlidingWindowLogStrategy(int limit, Duration window, TimeSource clock) {
        if (limit <= 0) throw new IllegalArgumentException("limit must be positive");
        Objects.requireNonNull(window, "window");
        long nanos = window.toNanos();
        if (nanos <= 0) throw new IllegalArgumentException("window must be positive");
        this.limit = limit;
        this.windowNanos = nanos;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public boolean allowRequest(String userId) {
        Deque<Long> times = accepted.computeIfAbsent(userId, ignored -> new ArrayDeque<>());
        synchronized (times) { // ArrayDeque itself is not thread-safe
            long now = clock.nowNanos();
            // Active interval is (now-window, now]; expiration at exactly 'window'.
            while (!times.isEmpty() && now - times.peekFirst() >= windowNanos) {
                times.removeFirst();
            }
            if (times.size() >= limit) return false;
            times.addLast(now); // Only admitted requests count toward quota.
            return true;
        }
    }
}
