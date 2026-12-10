package com.stars.bigbang.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.stars.bigbang.dto.RateLimitResult;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

@Component
public class RateLimiter {
    private final int bucketMaxTokens;
    private final int refillTokens;
    private final Duration refillPeriod;
    private final Cache<String, Bucket> cache;


    /**
     * Construit le rate limiter à partir de la configuration {@code bingbang.rate-limit.*}.
     * <p>
     * Chaque clé (par exemple une IP) reçoit son propre {@link Bucket}, conservé dans un cache
     * Caffeine borné. Une entrée est évincée après une période d'inactivité égale au temps
     * nécessaire pour remplir entièrement un bucket vide : passé ce délai, le bucket serait de
     * toute façon plein, donc le recréer à la prochaine requête revient au même.
     *
     * @param bucketMaxTokens nombre maximal de jetons dans un bucket (taille de la rafale autorisée)
     * @param refillTokens    nombre de jetons ajoutés à chaque période de recharge
     * @param refillPeriod    durée d'une période de recharge
     * @param cacheMaxEntries nombre maximal de buckets gardés en mémoire ; au-delà, Caffeine évince
     *                        les entrées les moins utiles
     */
    public RateLimiter(
            @Value("${bingbang.rate-limit.bucket.max-tokens}") int bucketMaxTokens,
            @Value("${bingbang.rate-limit.bucket.refill-tokens}") int refillTokens,
            @Value("${bingbang.rate-limit.bucket.refill-period}") Duration refillPeriod,
            @Value("${bingbang.rate-limit.cache.max-entries}") int cacheMaxEntries)
    {
        Duration cacheExpireAfterAccess = refillPeriod
                .multipliedBy(bucketMaxTokens)
                .dividedBy(refillTokens);

        this.bucketMaxTokens = bucketMaxTokens;
        this.refillTokens = refillTokens;
        this.refillPeriod = refillPeriod;
        this.cache = Caffeine.newBuilder()
                .maximumSize(cacheMaxEntries)
                .expireAfterAccess(cacheExpireAfterAccess)
                .build();
    }

    /**
     * Tente de consommer un jeton dans le bucket associé à {@code key}.
     * Le bucket est créé (plein) s'il n'existe pas encore dans le cache.
     *
     * @param key identifiant du client limité (par exemple son adresse IP)
     * @return un {@link RateLimitResult} indiquant si la requête est autorisée et, si elle ne
     *         l'est pas, le nombre de secondes à attendre avant qu'un jeton soit disponible
     */
    public RateLimitResult tryConsume(String key){
        Bucket bucket = this.cache.get(key,k-> newBucket());
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        return new RateLimitResult(probe.isConsumed(), TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill())+1);
    }

    /**
     * Crée un nouveau bucket plein, de capacité {@code bucketMaxTokens}, rechargé de façon
     * « greedy » : les {@code refillTokens} jetons sont ajoutés progressivement au fil de
     * {@code refillPeriod} plutôt qu'en une seule fois à la fin de la période.
     *
     * @return un bucket neuf, prêt à être stocké dans le cache
     */
    private Bucket newBucket(){
        Bandwidth bandwidth = Bandwidth.builder()
                .capacity(bucketMaxTokens)
                .refillGreedy(refillTokens, refillPeriod)
                .build();

        return Bucket.builder()
                .addLimit(bandwidth)
                .build();
    }
}
