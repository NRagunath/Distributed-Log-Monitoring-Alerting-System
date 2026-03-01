package com.logmonitor.ingestion.service;

import com.bucket4j.Bandwidth;
import com.bucket4j.Bucket;
import com.bucket4j.Refill;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rate limiter service using Bucket4j token bucket algorithm.
 * Each service gets its own bucket with a limit of ~14 tokens/sec (~50,000/hr).
 * Prevents any single service from flooding the ingestion pipeline.
 */
@Service
public class RateLimiterService {

    // ~50,000 logs per hour = ~833 per minute = ~14 per second
    private static final long CAPACITY = 200; // burst capacity
    private static final long REFILL_TOKENS = 200; // tokens added per interval
    private static final Duration REFILL_DURATION = Duration.ofSeconds(14); // per 14 seconds

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    /**
     * Attempts to consume 1 token for the given serviceId.
     * Returns true if allowed, false if rate limit exceeded.
     */
    public boolean tryConsume(String serviceId) {
        Bucket bucket = buckets.computeIfAbsent(serviceId, this::createNewBucket);
        return bucket.tryConsume(1);
    }

    /**
     * Attempts to consume {@code count} tokens for a batch request.
     */
    public boolean tryConsumeBatch(String serviceId, int count) {
        Bucket bucket = buckets.computeIfAbsent(serviceId, this::createNewBucket);
        return bucket.tryConsume(count);
    }

    private Bucket createNewBucket(String serviceId) {
        Bandwidth limit = Bandwidth.classic(CAPACITY, Refill.greedy(REFILL_TOKENS, REFILL_DURATION));
        return Bucket.builder().addLimit(limit).build();
    }
}
