# Rate Limiter — Low-Level Design (Java)

A runnable, **single-instance, in-memory Rate Limiter LLD** for interview practice. It implements three interchangeable strategies:

1. **Fixed Window Counter** — maximum 5 accepted requests per fixed 60-second window.
2. **Sliding Window Log** — maximum 5 accepted requests in *any rolling* 60-second window.
3. **Token Bucket** — capacity 5, initial burst of 5, replenish 1 token every 10 seconds.

The design deliberately stays at an appropriate **1–2 YOE** interview scope: Strategy Pattern, clear ownership, dependency injection, per-user isolation, and thread-safe check/update. No HTTP server, database, Redis or third-party dependencies are necessary.

## Quick start

Requires **JDK 17+** (`java` and `javac` on PATH). No Maven, Gradle, JUnit, or internet access required.

```bash
# From this directory
./scripts/run-demo.sh
./scripts/run-tests.sh
```

If the scripts aren't executable, run `bash scripts/run-demo.sh` and `bash scripts/run-tests.sh`.

**Equivalent manual commands** (for any OS):

```bash
# Compile all main/test .java files into out/test, then run tests:
mkdir -p out/test
javac --release 17 -d out/test $(find src -name '*.java')
java -cp out/test com.lld.ratelimiter.RateLimiterTests

# Demo (reuses the same compiled classes):
java -cp out/test com.lld.ratelimiter.Main
```

On Windows, use an IDE such as IntelliJ IDEA to run `Main` or `RateLimiterTests` (or adapt the `find` command in PowerShell).

## End-to-end request flow

1. The caller submits a `userId` and API path to **`RequestGateway`**.
2. `RequestGateway` validates the user ID (invalid ID -> **400**).
3. It invokes **`RateLimiter.allowRequest(userId)`**.
4. `RateLimiter` delegates to the injected **`RateLimitStrategy`**.
5. The strategy obtains the per-user state from a `ConcurrentHashMap` and locks **only that user's state** while calculating/resetting/refilling and consuming a permit.
6. If rejected, `RequestGateway` responds **429 Too Many Requests**; the business handler is *never invoked*.
7. If allowed, the request goes to **`RequestHandler`**, which returns **200** in the demo.

The example has no concrete `User` object because only `userId` is required; adding one would not change the rate-limit algorithm.

### Architecture / class diagram

```mermaid
classDiagram
    class RequestGateway {
        -RateLimiter rateLimiter
        -RequestHandler handler
        +handleRequest(userId, path) ApiResponse
    }
    class RateLimiter {
        -RateLimitStrategy strategy
        +allowRequest(userId) boolean
    }
    class RequestHandler {
        <<interface>>
        +handle(userId, path) ApiResponse
    }
    class RateLimitStrategy {
        <<interface>>
        +allowRequest(userId) boolean
    }
    class FixedWindowStrategy {
        -ConcurrentHashMap~String, WindowCounter~ counters
    }
    class SlidingWindowLogStrategy {
        -ConcurrentHashMap~String, Deque~ accepted
    }
    class TokenBucketStrategy {
        -ConcurrentHashMap~String, Bucket~ buckets
    }
    class TimeSource {
        <<interface>>
        +nowNanos() long
    }
    class SystemTimeSource {
        +nowNanos() long
    }
    class ApiResponse {
        <<record>>
        +statusCode int
        +message String
    }
    RequestGateway --> RateLimiter
    RequestGateway --> RequestHandler
    RequestGateway ..> ApiResponse
    RateLimiter --> RateLimitStrategy
    RateLimitStrategy <|.. FixedWindowStrategy
    RateLimitStrategy <|.. SlidingWindowLogStrategy
    RateLimitStrategy <|.. TokenBucketStrategy
    FixedWindowStrategy --> TimeSource
    SlidingWindowLogStrategy --> TimeSource
    TokenBucketStrategy --> TimeSource
    TimeSource <|.. SystemTimeSource
```

### Request sequence diagram

```mermaid
sequenceDiagram
    actor Client
    participant Gateway as RequestGateway
    participant Limiter as RateLimiter
    participant Strategy as RateLimitStrategy
    participant Handler as RequestHandler
    Client->>Gateway: handleRequest(userId, path)
    alt invalid userId
        Gateway-->>Client: 400 Bad Request
    else valid userId
        Gateway->>Limiter: allowRequest(userId)
        Limiter->>Strategy: allowRequest(userId)
        Note over Strategy: Lock this user's state only<br/>Expire/reset/refill + atomic check/consume
        Strategy-->>Limiter: true / false
        Limiter-->>Gateway: true / false
        alt denied
            Gateway-->>Client: 429 Too Many Requests
        else admitted
            Gateway->>Handler: handle(userId, path)
            Handler-->>Gateway: ApiResponse(200)
            Gateway-->>Client: 200 OK
        end
    end
```

## Class responsibilities

| Class | Single responsibility |
| --- | --- |
| `RequestGateway` | Validate, call limiter, reject or forward. |
| `RateLimiter` | Expose a stable admission API and delegate to the selected strategy. |
| `RateLimitStrategy` | Strategy Pattern contract for rate-limit decisions. |
| `FixedWindowStrategy` | Store one counter and window ID per user. |
| `SlidingWindowLogStrategy` | Store admitted timestamps in a deque per user. |
| `TokenBucketStrategy` | Store tokens and refill time per user. |
| `RequestHandler` | Process admitted requests; no knowledge of rate limiting. |
| `TimeSource` | Inject monotonic elapsed time for repeatable tests. |
| `ApiResponse` | Minimal response status/message record (not an actual HTTP transport). |

## Algorithms and examples

### 1. Fixed Window Counter

Per-user state: `(windowId, count)`.

```java
long windowId = Math.floorDiv(clock.nowNanos(), windowNanos);
if (windowId != state.windowId) {
    state.windowId = windowId;
    state.count = 0;
}
if (state.count >= limit) return false;
state.count++;
return true;
```

Windows are **fixed**, not anchored to a user's first request. Example for a 60-second window: 55–59 seconds may contain 5 accepted calls, and 60–64 seconds another 5. That is 10 in 10 seconds. Time is measured against the arbitrary origin of a monotonic clock; it needn't be a wall-clock minute boundary.

**Time:** O(1) average per request. **Space:** O(U) for U retained users.

### 2. Sliding Window Log

Per-user state: deque of timestamps for **accepted requests only**.

```java
while (!timestamps.isEmpty()
       && now - timestamps.peekFirst() >= windowNanos) {
    timestamps.removeFirst();
}
if (timestamps.size() >= limit) return false;
timestamps.addLast(now);
return true;
```

At time `now=65s` and window `60s`, a timestamp at `5s` is expired. The active interval is **(5s, 65s]**. Expire items from the front (FIFO); reject without inserting a new timestamp.

**Time:** O(1) *amortized* per request (each accepted timestamp is inserted and removed at most once). **Space:** O(U × L), where L is the per-user limit.

### 3. Token Bucket

Per-user state: `(tokens, lastRefillNanos)`; a bucket starts full.

```java
long elapsed = now - state.lastRefillNanos;
long earned = elapsed / refillIntervalNanos;
state.tokens = (int) Math.min(capacity, state.tokens + earned);
state.lastRefillNanos += earned * refillIntervalNanos;
// If full, reset lastRefillNanos to 'now' to discard excess credit.
// Then, if tokens > 0, consume one and allow; otherwise reject.
```

**Example from our discussion:** A bucket has 0 tokens and `lastRefillTime=12s`. At `37s` elapsed time is 25 seconds, so 2 tokens accrue and `lastRefillTime` becomes **32s** (the 5-second remainder is preserved). The arriving request consumes one, leaving 1 token.

When a bucket reaches full capacity, extra elapsed time is discarded rather than banked. This is a **discrete-token** model: one full token per refill interval, not a continuously accruing floating-point token balance.

**Time:** O(1) average per request. **Space:** O(U).

> Note: A token bucket allows bursts and refills gradually. It does **not** enforce the strict rolling-window guarantee of Sliding Window Log. The exact choice depends on the business requirement.

## Concurrency: why two levels of protection?

Each strategy uses a **`ConcurrentHashMap`** for safe, concurrent lookup and initialization of per-user state. Then it enters **`synchronized(userState)`** to protect the entire operation:

1. Read time / expire or refill state.
2. Check whether a permit is available.
3. Consume the permit and record updated state.

This is one **atomic critical section** for a user. Two threads from the *same* user cannot both consume a single permit; users A and B can proceed concurrently. Locking the entire strategy instead would needlessly serialize unrelated users.

```java
Bucket bucket = buckets.computeIfAbsent(userId, id -> new Bucket(...));
synchronized (bucket) {
    refill(bucket, clock.nowNanos());
    if (bucket.tokens == 0) return false;
    bucket.tokens--;
    return true;
}
```

The map itself being concurrent is *not* enough: ordinary integer reads and writes in the mutable value are not atomic as a group.

## Important assumptions / trade-offs

- **Single JVM, in-memory only.** In a multi-instance deployment each instance would keep a separate count; use a shared store such as Redis with atomic operations/scripts for distributed enforcement.
- **Monotonic clock.** `System.nanoTime()` measures durations and isn't a wall-clock timestamp. Tests inject a fake `TimeSource` so no sleeping is necessary.
- **Per-user time ordering.** Calls for a given user are serialized by its state lock. No wall-clock time corrections or out-of-order historical requests are supported.
- **User ID is trusted from the caller in this demo.** A production gateway should derive it from authenticated identity (or a trusted key/IP-based policy), not an arbitrary user-provided field.
- **State eviction omitted.** Maps retain users indefinitely, though per-user sliding timestamp memory is bounded by the limit. Add expiry/TTL and safe cleanup for production memory hygiene.
- **No HTTP server.** `ApiResponse` models status codes only; real frameworks would send HTTP 429 (often with a `Retry-After` header) through a middleware/filter.
- **No starvation/fairness guarantee, metrics, or dynamic per-route tiering.** Those are extensions beyond this basic LLD.
- **Synchronized is deliberately used for clarity.** Fine-grained locks, `ReentrantLock`, and atomic CAS are possible, but add complexity without improving this exercise's core design.

## Design decisions & patterns

- **Strategy Pattern:** swapping Fixed Window, Sliding Window, or Token Bucket requires only a constructor-injected implementation of `RateLimitStrategy`.
- **SRP:** gateway routing, request processing, and admission policy live in separate classes.
- **Open/Closed Principle:** add another strategy implementation without modifying the gateway or rate limiter.
- **Dependency Injection:** limiter accepts a strategy; strategies accept a clock; gateway accepts a handler.
- **Thread safety:** per-user state locking provides correct limits even for simultaneous requests.

## Automated tests

Run `./scripts/run-tests.sh`. Tests use a manually controlled monotonic clock and exercise:

- Fixed-window quota and precise 60-second boundary.
- Fixed windows versus first-request-anchored windows.
- Separate quotas for different users.
- Exact sliding-window expiration; rejected requests not counted.
- Token Bucket bursts, 25-second refill -> 2 tokens, 5-second remainder and full-capacity behavior.
- Gateway's `200`, `400`, `429` response paths and handler delegation.
- Invalid configuration validation.
- 100 concurrent requests from one user and 300 concurrent requests distributed among 10 users, for all three strategies.

No test framework dependency is required; the test runner throws `AssertionError` if anything is wrong.

## Interview revision notes (1–2 YOE)

**30-second summary:** "I separate the API gateway from an injected `RateLimitStrategy`. The gateway checks the strategy before calling the business handler. Fixed Window stores `(windowId, count)`, Sliding Window stores accepted timestamps in a deque, and Token Bucket stores `(tokens, lastRefillTime)`. Each per-user state is held in a concurrent map and synchronized during read-check-update, so same-user requests are serialized without blocking other users."

**Common follow-ups:**

1. **Why not two HashMaps for timestamp and count?** A small state object keeps related mutable data together under the same lock.
2. **Why not a timer every 60 seconds?** Lazy resets/refills compute on demand and avoid background jobs for idle users.
3. **Why deque for sliding log?** Oldest timestamps expire first; O(1) operations at both ends.
4. **Why store only admitted timestamps?** Rejected attempts must not consume quota.
5. **Why not lock the entire gateway?** It would serialize all users and harm throughput.
6. **Why not Redis now?** Requirements explicitly say one instance; call out a shared atomic store for distributed scaling.
7. **Which algorithm to choose?** Fixed Window is simplest but has boundary bursts; Sliding Window Log provides exact rolling limits with timestamp memory; Token Bucket accommodates controlled bursts with gradual refill.

## Folder structure

```text
Rate-Limiter-LLD/
├── README.md
├── scripts/
│   ├── run-demo.sh
│   └── run-tests.sh
└── src/
    ├── main/java/com/lld/ratelimiter/
    │   ├── Main.java
    │   ├── ApiResponse.java
    │   ├── RequestGateway.java
    │   ├── RequestHandler.java
    │   ├── RateLimiter.java
    │   ├── RateLimitStrategy.java
    │   ├── strategy/
    │   │   ├── FixedWindowStrategy.java
    │   │   ├── SlidingWindowLogStrategy.java
    │   │   └── TokenBucketStrategy.java
    │   └── time/
    │       ├── TimeSource.java
    │       └── SystemTimeSource.java
    └── test/java/com/lld/ratelimiter/
        └── RateLimiterTests.java
```
