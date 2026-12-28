package com.example.backendstack.util;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe sliding-window per-IP rate limiter for public AI and support endpoints.
 */
@Component
public class RateLimiterUtil {

    private final Map<String, Map<String, Deque<Long>>> buckets = new ConcurrentHashMap<>();

    public boolean isLimited(String bucketName, String rawKey, Duration window, int maxRequests) {
        String key = (rawKey == null || rawKey.isBlank()) ? "unknown" : rawKey;
        long now = System.currentTimeMillis();
        long cutoff = now - window.toMillis();

        Map<String, Deque<Long>> bucket = buckets.computeIfAbsent(bucketName, ignored -> new ConcurrentHashMap<>());
        Deque<Long> timestamps = bucket.computeIfAbsent(key, ignored -> new ArrayDeque<>());

        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) {
                timestamps.removeFirst();
            }
            if (timestamps.size() >= maxRequests) {
                return true;
            }
            timestamps.addLast(now);
            return false;
        }
    }
}
