package com.stars.bigbang.security;

import com.stars.bigbang.dto.RateLimitResult;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RateLimiterTest {

    private static final int MAX_TOKENS = 2;
    private static final String KEY = "guest 82.64.1.10";
    private static final String OTHER_KEY = "guest 90.12.5.33";

    @Test
    void allowsMaxTokensCallsThenRefuses() {
        RateLimiter rateLimiter = rateLimiter(MAX_TOKENS, Duration.ofHours(1));

        assertTrue(rateLimiter.tryConsume(KEY).allowed());
        assertTrue(rateLimiter.tryConsume(KEY).allowed());
        assertFalse(rateLimiter.tryConsume(KEY).allowed());
    }

    @Test
    void anEmptyBucketDoesNotBlockAnotherKey() {
        RateLimiter rateLimiter = rateLimiter(MAX_TOKENS, Duration.ofHours(1));
        emptyBucket(rateLimiter);

        assertTrue(rateLimiter.tryConsume(OTHER_KEY).allowed());
        assertFalse(rateLimiter.tryConsume(KEY).allowed());
    }

    /** 2 jetons par heure, rendus progressivement : le prochain arrive dans 30 minutes, pas dans une heure. */
    @Test
    void refusalGivesTheDelayBeforeTheNextTokenInSeconds() {
        RateLimiter rateLimiter = rateLimiter(MAX_TOKENS, Duration.ofHours(1));
        emptyBucket(rateLimiter);

        RateLimitResult result = rateLimiter.tryConsume(KEY);

        assertFalse(result.allowed());
        // marge basse : quelques secondes ont pu s'écouler sur une machine lente
        assertTrue(result.retryAfterSeconds() > 1_740 && result.retryAfterSeconds() <= 1_801,
                "délai inattendu : " + result.retryAfterSeconds());
    }

    /** Une période de moins d'une heure ne doit pas donner une expiration nulle, qui oublierait chaque seau aussitôt. */
    @Test
    void stillLimitsWhenTheRefillPeriodIsShorterThanAnHour() {
        RateLimiter rateLimiter = rateLimiter(MAX_TOKENS, Duration.ofMinutes(30));
        emptyBucket(rateLimiter);

        assertFalse(rateLimiter.tryConsume(KEY).allowed());
    }

    @Test
    void aTokenComesBackAfterTheDelay() throws InterruptedException {
        // 1 jeton toutes les 500 ms
        RateLimiter rateLimiter = rateLimiter(1, Duration.ofMillis(500));
        assertTrue(rateLimiter.tryConsume(KEY).allowed());

        Thread.sleep(700);

        assertTrue(rateLimiter.tryConsume(KEY).allowed());
    }

    private static RateLimiter rateLimiter(int tokens, Duration refillPeriod) {
        return new RateLimiter(tokens, tokens, refillPeriod, 100);
    }

    private static void emptyBucket(RateLimiter rateLimiter) {
        for (int i = 0; i < MAX_TOKENS; i++) {
            assertTrue(rateLimiter.tryConsume(KEY).allowed());
        }
    }
}
