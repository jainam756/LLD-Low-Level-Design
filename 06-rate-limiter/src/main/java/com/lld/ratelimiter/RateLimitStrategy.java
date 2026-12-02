package com.lld.ratelimiter;

/** Strategy Pattern: each implementation owns its own per-user rate-limit state. */
@FunctionalInterface
public interface RateLimitStrategy {
    /** Returns true if this request can consume a permit. Rejected calls consume nothing. */
    boolean allowRequest(String userId);
}
