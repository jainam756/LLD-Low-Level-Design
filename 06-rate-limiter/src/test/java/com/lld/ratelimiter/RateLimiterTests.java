package com.lld.ratelimiter;

import com.lld.ratelimiter.strategy.FixedWindowStrategy;
import com.lld.ratelimiter.strategy.SlidingWindowLogStrategy;
import com.lld.ratelimiter.strategy.TokenBucketStrategy;
import com.lld.ratelimiter.time.TimeSource;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Dependency-free behavioral and concurrent tests. Run with scripts/run-tests.sh. */
public final class RateLimiterTests {
    private static int checks;
    private static int testCases;

    private static final class ManualTimeSource implements TimeSource {
        private final AtomicLong time;

        ManualTimeSource(long seconds) {
            this.time = new AtomicLong(Duration.ofSeconds(seconds).toNanos());
        }

        @Override
        public long nowNanos() {
            return time.get();
        }

        void atSeconds(long seconds) {
            long next = Duration.ofSeconds(seconds).toNanos();
            if (next < time.get()) throw new IllegalArgumentException("Clock must not go backwards");
            time.set(next);
        }
    }

    @FunctionalInterface
    private interface TestCase {
        void run() throws Exception;
    }

    public static void main(String[] args) throws Exception {
        run("fixed window: quota and exact boundary", RateLimiterTests::fixedWindowBoundary);
        run("fixed window: truly fixed, not first-request anchored", RateLimiterTests::fixedWindowNotAnchored);
        run("fixed window: independent users", RateLimiterTests::fixedWindowUsers);
        run("sliding window: rolling expiry boundary", RateLimiterTests::slidingWindowBoundary);
        run("sliding window: rejected requests never consume slots", RateLimiterTests::slidingRejectedNotRecorded);
        run("token bucket: burst, refill and fractional remainder", RateLimiterTests::tokenBucketPartialRefill);
        run("token bucket: discard credit while full", RateLimiterTests::tokenBucketFullCap);
        run("gateway: 200, 400, 429 and delegation", RateLimiterTests::gatewayFlow);
        run("validation: reject invalid configuration", RateLimiterTests::configValidation);
        run("concurrency: one user, all strategies", RateLimiterTests::concurrentOneUser);
        run("concurrency: many users, all strategies", RateLimiterTests::concurrentManyUsers);
        System.out.printf("%nPASS: %d test cases, %d assertions.%n", testCases, checks);
    }

    private static void run(String name, TestCase test) throws Exception {
        test.run();
        testCases++;
        System.out.println("PASS " + name);
    }

    private static void fixedWindowBoundary() {
        ManualTimeSource time = new ManualTimeSource(0);
        RateLimiter limiter = new RateLimiter(new FixedWindowStrategy(5, Duration.ofSeconds(60), time));
        for (int i = 0; i < 5; i++) check(limiter.allowRequest("a"), "first five allowed");
        time.atSeconds(59);
        check(!limiter.allowRequest("a"), "sixth must be rejected at t=59");
        time.atSeconds(60);
        check(limiter.allowRequest("a"), "reset exactly at boundary");
    }

    private static void fixedWindowNotAnchored() {
        ManualTimeSource time = new ManualTimeSource(25);
        RateLimiter limiter = new RateLimiter(new FixedWindowStrategy(1, Duration.ofMinutes(1), time));
        check(limiter.allowRequest("a"), "first t=25");
        time.atSeconds(59);
        check(!limiter.allowRequest("a"), "t=59 same fixed window");
        time.atSeconds(60);
        check(limiter.allowRequest("a"), "t=60 starts next fixed window");
    }

    private static void fixedWindowUsers() {
        ManualTimeSource time = new ManualTimeSource(0);
        RateLimiter limiter = new RateLimiter(new FixedWindowStrategy(1, Duration.ofMinutes(1), time));
        check(limiter.allowRequest("a"), "a allowed");
        check(!limiter.allowRequest("a"), "a rejected");
        check(limiter.allowRequest("b"), "b independent");
    }

    private static void slidingWindowBoundary() {
        ManualTimeSource time = new ManualTimeSource(0);
        RateLimiter limiter = new RateLimiter(new SlidingWindowLogStrategy(5, Duration.ofSeconds(60), time));
        for (int i = 0; i < 5; i++) {
            time.atSeconds(i);
            check(limiter.allowRequest("a"), "request " + i + " allowed");
        }
        time.atSeconds(59);
        check(!limiter.allowRequest("a"), "within rolling minute -> reject");
        time.atSeconds(60);
        check(limiter.allowRequest("a"), "request at 0 expired exactly at 60");
        check(!limiter.allowRequest("a"), "still five in rolling minute");
        time.atSeconds(61);
        check(limiter.allowRequest("a"), "request at 1 expired");
    }

    private static void slidingRejectedNotRecorded() {
        ManualTimeSource time = new ManualTimeSource(0);
        RateLimiter limiter = new RateLimiter(new SlidingWindowLogStrategy(1, Duration.ofSeconds(60), time));
        check(limiter.allowRequest("a"), "first admitted");
        time.atSeconds(10);
        check(!limiter.allowRequest("a"), "second rejected");
        time.atSeconds(59);
        check(!limiter.allowRequest("a"), "third rejected");
        time.atSeconds(60);
        check(limiter.allowRequest("a"), "old rejected requests did not extend wait");
    }

    private static void tokenBucketPartialRefill() {
        ManualTimeSource time = new ManualTimeSource(12);
        RateLimiter limiter = new RateLimiter(new TokenBucketStrategy(5, Duration.ofSeconds(10), time));
        for (int i = 0; i < 5; i++) check(limiter.allowRequest("a"), "initial 5 tokens");
        check(!limiter.allowRequest("a"), "empty bucket rejects");
        time.atSeconds(37); // 25 seconds -> 2 tokens, internal lastRefill becomes 32
        check(limiter.allowRequest("a"), "first refilled token at 37");
        check(limiter.allowRequest("a"), "second refilled token at 37");
        check(!limiter.allowRequest("a"), "only two tokens accrued");
        time.atSeconds(41);
        check(!limiter.allowRequest("a"), "9 sec since last refill -> 0 new tokens");
        time.atSeconds(42);
        check(limiter.allowRequest("a"), "10 sec since t=32 -> new token");
    }

    private static void tokenBucketFullCap() {
        ManualTimeSource time = new ManualTimeSource(0);
        RateLimiter limiter = new RateLimiter(new TokenBucketStrategy(2, Duration.ofSeconds(10), time));
        time.atSeconds(100); // untouched, still at capacity 2 rather than 12
        check(limiter.allowRequest("a"), "new bucket created full");
        check(limiter.allowRequest("a"), "second token");
        check(!limiter.allowRequest("a"), "no banked tokens");
        time.atSeconds(109);
        check(!limiter.allowRequest("a"), "9 sec insufficient");
        time.atSeconds(110);
        check(limiter.allowRequest("a"), "10 sec sufficient");

        // Existing bucket goes empty, spends a long time idle, then refills only to capacity.
        ManualTimeSource anotherTime = new ManualTimeSource(0);
        RateLimiter other = new RateLimiter(new TokenBucketStrategy(2, Duration.ofSeconds(10), anotherTime));
        check(other.allowRequest("same"), "consume original token #1");
        check(other.allowRequest("same"), "consume original token #2");
        anotherTime.atSeconds(100);
        check(other.allowRequest("same"), "refills to at most 2 at t=100");
        check(other.allowRequest("same"), "second token of cap");
        check(!other.allowRequest("same"), "no banked surplus tokens");
        anotherTime.atSeconds(109);
        check(!other.allowRequest("same"), "cannot bank unused time at capacity");
        anotherTime.atSeconds(110);
        check(other.allowRequest("same"), "next token at t=110");
    }

    private static void gatewayFlow() {
        ManualTimeSource time = new ManualTimeSource(0);
        AtomicInteger handled = new AtomicInteger();
        RequestGateway gateway = new RequestGateway(
                new RateLimiter(new FixedWindowStrategy(1, Duration.ofMinutes(1), time)),
                (userId, path) -> {
                    handled.incrementAndGet();
                    return ApiResponse.ok(userId + " => " + path);
                });
        check(gateway.handleRequest(" ", "/hello").statusCode() == 400, "invalid ID 400");
        check(gateway.handleRequest("a", "/hello").statusCode() == 200, "accepted 200");
        check(gateway.handleRequest("a", "/hello").statusCode() == 429, "excess 429");
        check(gateway.handleRequest("b", "/hello").statusCode() == 200, "b independent");
        check(handled.get() == 2, "business handler called only for admitted requests");
    }

    private static void configValidation() {
        ManualTimeSource time = new ManualTimeSource(0);
        expectThrows(() -> new FixedWindowStrategy(0, Duration.ofSeconds(60), time));
        expectThrows(() -> new SlidingWindowLogStrategy(5, Duration.ZERO, time));
        expectThrows(() -> new TokenBucketStrategy(-1, Duration.ofSeconds(10), time));
        expectThrows(() -> new RateLimiter(new FixedWindowStrategy(1, Duration.ofMinutes(1), time))
                .allowRequest(" "));
    }

    private static void concurrentOneUser() throws Exception {
        ManualTimeSource time = new ManualTimeSource(0);
        for (RateLimitStrategy strategy : strategies(time, 5)) {
            AtomicInteger successes = new AtomicInteger();
            executeConcurrent(100, i -> {
                if (strategy.allowRequest("same-user")) successes.incrementAndGet();
            });
            check(successes.get() == 5, "only 5 of 100 concurrent calls admitted");
        }
    }

    private static void concurrentManyUsers() throws Exception {
        ManualTimeSource time = new ManualTimeSource(0);
        int users = 10;
        int perUser = 30;
        for (RateLimitStrategy strategy : strategies(time, 5)) {
            AtomicInteger[] successes = new AtomicInteger[users];
            for (int i = 0; i < users; i++) successes[i] = new AtomicInteger();
            executeConcurrent(users * perUser, i -> {
                int user = i % users;
                if (strategy.allowRequest("u" + user)) successes[user].incrementAndGet();
            });
            for (int i = 0; i < users; i++) {
                check(successes[i].get() == 5, "user " + i + " has exactly five permits");
            }
        }
    }

    private static List<RateLimitStrategy> strategies(TimeSource time, int limit) {
        return List.of(
                new FixedWindowStrategy(limit, Duration.ofSeconds(60), time),
                new SlidingWindowLogStrategy(limit, Duration.ofSeconds(60), time),
                new TokenBucketStrategy(limit, Duration.ofSeconds(10), time));
    }

    @FunctionalInterface
    private interface IndexedAction {
        void run(int index);
    }

    private static void executeConcurrent(int tasks, IndexedAction action) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(16);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(tasks);
        List<Throwable> errors = java.util.Collections.synchronizedList(new ArrayList<>());
        try {
            for (int i = 0; i < tasks; i++) {
                final int index = i;
                pool.execute(() -> {
                    try {
                        start.await();
                        action.run(index);
                    } catch (Throwable t) {
                        errors.add(t);
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            if (!done.await(10, TimeUnit.SECONDS)) {
                throw new AssertionError("Concurrent test timed out");
            }
            if (!errors.isEmpty()) {
                throw new AssertionError("Concurrent worker failed", errors.get(0));
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private static void check(boolean condition, String why) {
        checks++;
        if (!condition) throw new AssertionError(why);
    }

    private static void expectThrows(Runnable action) {
        checks++;
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected IllegalArgumentException");
    }
}
