package com.stars.bigbang.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.stars.bigbang.dto.payload.RateLimitResult;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.temporal.ChronoUnit;

@Component
public class RateLimiter {
    private final int bucketCapacity;
    private final int refillTokens;
    private final Duration refillPeriod;
    private final Cache<String, Bucket> cache;


    public RateLimiter(
            @Value("${bingbang.rate-limit.guest.capacity}") int bucketCapacity,
            @Value("${bingbang.rate-limit.guest.refill-tokens}") int refillTokens,
            @Value("${bingbang.rate-limit.guest.refill-period}") Duration refillPeriod,
            @Value("${bingbang.rate-limit.cache.max-entries}") int cacheMaxEntries)
    {
        Duration cacheExpireAfterAccess = Duration
                .ofHours(bucketCapacity)
                .dividedBy(refillTokens)
                .multipliedBy(refillPeriod.toHours());

        this.bucketCapacity = bucketCapacity;
        this.refillTokens = refillTokens;
        this.refillPeriod = refillPeriod;
        this.cache = Caffeine.newBuilder()
                .maximumSize(cacheMaxEntries)
                .expireAfterAccess(cacheExpireAfterAccess)
                .build();
    }

    public RateLimitResult tryConsume(String key){
        Bucket bucket = this.cache.get(key,k-> newBucket());
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        return new RateLimitResult(probe.isConsumed(), probe.getNanosToWaitForRefill());
    }

    private Bucket newBucket(){
        Bandwidth bandwidth = Bandwidth.builder()
                .capacity(bucketCapacity)
                .refillGreedy(refillTokens, refillPeriod)
                .build();

        return Bucket.builder()
                .addLimit(bandwidth)
                .build();
    }
}
