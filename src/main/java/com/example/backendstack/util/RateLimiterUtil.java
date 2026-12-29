package com.example.backendstack.util;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Per-process sliding windows. A named bucket has a single window duration. */
@Component
public class RateLimiterUtil {
    private static final int MAX_KEYS = 20_000;
    private final Map<String, LinkedHashMap<String, Deque<Long>>> buckets = new ConcurrentHashMap<>();

    public boolean isLimited(String bucketName, String rawKey, Duration window, int maxRequests) {
        String key = rawKey == null || rawKey.isBlank() ? "unknown" : rawKey;
        var bucket = buckets.computeIfAbsent(bucketName, ignored -> new LinkedHashMap<>());
        synchronized (bucket) {
            long now = System.nanoTime();
            long duration = window.toNanos();
            // The oldest last-accepted request is first. Rejected requests never extend a window.
            while (!bucket.isEmpty() && now - bucket.firstEntry().getValue().getLast() >= duration) {
                bucket.pollFirstEntry();
            }
            Deque<Long> times = bucket.get(key);
            if (times == null) {
                if (bucket.size() >= MAX_KEYS) return true;
                times = new ArrayDeque<>();
            }
            while (!times.isEmpty() && now - times.getFirst() >= duration) {
                times.removeFirst();
            }
            if (times.size() >= maxRequests) return true;
            times.addLast(now);
            bucket.putLast(key, times);
            return false;
        }
    }
}
