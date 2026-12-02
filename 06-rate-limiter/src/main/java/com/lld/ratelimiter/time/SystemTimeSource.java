package com.lld.ratelimiter.time;

/** nanoTime is for elapsed durations, not Unix timestamps. */
public final class SystemTimeSource implements TimeSource {
    @Override
    public long nowNanos() {
        return System.nanoTime();
    }
}
