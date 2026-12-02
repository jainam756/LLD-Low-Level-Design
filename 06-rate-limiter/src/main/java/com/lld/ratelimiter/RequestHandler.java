package com.lld.ratelimiter;

/** Business logic executes only after the gateway admits the request. */
@FunctionalInterface
public interface RequestHandler {
    ApiResponse handle(String userId, String path);
}
