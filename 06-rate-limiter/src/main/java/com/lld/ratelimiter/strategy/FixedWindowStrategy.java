package com.lld.ratelimiter.strategy;

import com.lld.ratelimiter.RateLimitStrategy;
import com.lld.ratelimiter.time.TimeSource;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fixed, epoch-aligned windows in the monotonic clock's time domain.
 * For each user, allow up to limit calls within each windowId = floor(now / window).
 * Boundary bursts are possible by design.
 */
public final class FixedWindowStrategy implements RateLimitStrategy {
    private final int limit;
    private final long windowNanos;
    private final TimeSource clock;
    private final ConcurrentHashMap<String, WindowCounter> counters = new ConcurrentHashMap<>();

    private static final class WindowCounter {
        long windowId = Long.MIN_VALUE;
        int count;
    }

    public FixedWindowStrategy(int limit, Duration window, TimeSource clock) {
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
        WindowCounter counter = counters.computeIfAbsent(userId, ignored -> new WindowCounter());
        synchronized (counter) { // atomic check + reset + increment, but not a global lock
            long windowId = Math.floorDiv(clock.nowNanos(), windowNanos);
            if (counter.windowId != windowId) {
                counter.windowId = windowId;
                counter.count = 0;
            }
            if (counter.count >= limit) return false;
            counter.count++;
            return true;
        }
    }
}
