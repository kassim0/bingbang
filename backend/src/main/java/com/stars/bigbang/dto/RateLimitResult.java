package com.stars.bigbang.dto;

public record RateLimitResult(boolean allowed, long retryAfterSeconds) {
}
