package com.lld.ratelimiter;

/** Minimal HTTP-like response for this in-memory LLD simulation. */
public record ApiResponse(int statusCode, String message) {
    public static ApiResponse badRequest() {
        return new ApiResponse(400, "Missing userId");
    }

    public static ApiResponse tooManyRequests() {
        return new ApiResponse(429, "Too Many Requests");
    }

    public static ApiResponse ok(String message) {
        return new ApiResponse(200, message);
    }
}
