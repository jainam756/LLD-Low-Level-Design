package com.lld.ratelimiter;

import java.util.Objects;

/** A small facade that delegates admission decisions to a replaceable strategy. */
public final class RateLimiter {
    private final RateLimitStrategy strategy;

    public RateLimiter(RateLimitStrategy strategy) {
        this.strategy = Objects.requireNonNull(strategy, "strategy");
    }

    public boolean allowRequest(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("userId cannot be blank");
        }
        return strategy.allowRequest(userId);
    }
}
