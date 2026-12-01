package com.stars.bigbang.dto.payload;

public record RateLimitResult(boolean allowed, long retryAfterSeconds) {
}
