package com.lld.ratelimiter.time;

/** Monotonic elapsed-time source, in nanoseconds. Injectable for deterministic tests. */
@FunctionalInterface
public interface TimeSource {
    long nowNanos();
}
