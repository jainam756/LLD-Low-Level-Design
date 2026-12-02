package com.lld.ratelimiter;

import com.lld.ratelimiter.strategy.FixedWindowStrategy;
import com.lld.ratelimiter.strategy.SlidingWindowLogStrategy;
import com.lld.ratelimiter.strategy.TokenBucketStrategy;
import com.lld.ratelimiter.time.SystemTimeSource;
import com.lld.ratelimiter.time.TimeSource;
import java.time.Duration;

/** Runnable demo: no web server or external dependencies required. */
public final class Main {
    public static void main(String[] args) {
        TimeSource clock = new SystemTimeSource();
        demo("Fixed window", new FixedWindowStrategy(5, Duration.ofMinutes(1), clock));
        demo("Sliding window log", new SlidingWindowLogStrategy(5, Duration.ofMinutes(1), clock));
        demo("Token bucket", new TokenBucketStrategy(5, Duration.ofSeconds(10), clock));
    }

    private static void demo(String name, RateLimitStrategy strategy) {
        System.out.println("\n== " + name + " ==");
        RequestGateway gateway = new RequestGateway(
                new RateLimiter(strategy),
                (userId, path) -> ApiResponse.ok("Served " + path + " for " + userId)
        );
        for (int request = 1; request <= 7; request++) {
            ApiResponse response = gateway.handleRequest("alice", "/products");
            System.out.printf("Alice request #%d -> %d %s%n",
                    request, response.statusCode(), response.message());
        }
        ApiResponse bob = gateway.handleRequest("bob", "/products");
        System.out.printf("Bob's first request -> %d %s%n",
                bob.statusCode(), bob.message());
    }
}
