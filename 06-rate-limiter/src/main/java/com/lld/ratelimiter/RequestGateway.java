package com.lld.ratelimiter;

import java.util.Objects;

/** Entry point: validate -> rate limit -> forward to business handler. */
public final class RequestGateway {
    private final RateLimiter rateLimiter;
    private final RequestHandler handler;

    public RequestGateway(RateLimiter rateLimiter, RequestHandler handler) {
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter");
        this.handler = Objects.requireNonNull(handler, "handler");
    }

    public ApiResponse handleRequest(String userId, String path) {
        if (userId == null || userId.isBlank()) {
            return ApiResponse.badRequest();
        }
        if (!rateLimiter.allowRequest(userId)) {
            return ApiResponse.tooManyRequests();
        }
        return handler.handle(userId, path);
    }
}
