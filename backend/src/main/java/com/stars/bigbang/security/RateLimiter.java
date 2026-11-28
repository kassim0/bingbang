package com.stars.bigbang.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bucket;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.temporal.ChronoUnit;

@Component
public class RateLimiter {
    private static final int CACHE_MAX_ENTRIES = 5;
    private static final Duration cacheDuration = Duration.of(10, ChronoUnit.MINUTES);
    private final Cache<String, Bucket> cache;

    public RateLimiter(Cache<String, Bucket> cache) {
        this.cache = Caffeine.newBuilder()
                .maximumSize(CACHE_MAX_ENTRIES)
                .expireAfterWrite(cacheDuration)   // une entrée est oubliée après X minutes
                .build();
    }

    public boolean tryConsume(String key){

        cache.get(key, key -> k -> newBucket());

        return true;
    }
}
