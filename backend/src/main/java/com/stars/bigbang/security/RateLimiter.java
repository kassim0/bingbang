package com.stars.bigbang.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BandwidthBuilder;
import io.github.bucket4j.Bucket;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.temporal.ChronoUnit;

@Component
public class RateLimiter {
    private int CACHE_MAX_ENTRIES;
    private int TOKEN_LIMIT;
    private Duration REFILL_DURATION;
    private final Cache<String, Bucket> cache;


    public RateLimiter(
            @Value(value = "${bingbang.rate-limit.guest.capacity}") int CACHE_MAX_ENTRIES,
            @Value(value = "${bingbang.rate-limit.guest.token-limit}") int TOKEN_LIMIT,
            @Value(value = "${bingbang.rate-limit.guest.refill-duration}") Duration REFILL_DURATION,
            @Value(value = "${bingbang.rate-limit.ip.duration}") Duration CACHE_DURATION,
            @Value(value = "${bingbang.rate-limit.ip.capacity}") int CACHE_CAPACITY)
    {
        this.CACHE_MAX_ENTRIES = CACHE_MAX_ENTRIES;
        this.TOKEN_LIMIT = TOKEN_LIMIT;
        this.REFILL_DURATION = REFILL_DURATION;
        this.cache = Caffeine.newBuilder()
                .maximumSize(CACHE_CAPACITY)
                .expireAfterWrite(CACHE_DURATION)  // une entrée est oubliée après X minutes
                .build();
    }

    public boolean tryConsume(String key){

        return true;
    }

    private Bucket newBucket(){
        Bandwidth bandwidth = Bandwidth.builder()
                .capacity(CACHE_MAX_ENTRIES)
                .refillGreedy(TOKEN_LIMIT,REFILL_DURATION)
                .build();

        Bucket newBucket = Bucket.builder()
                .addLimit(bandwidth)
                .build();

    }
}
