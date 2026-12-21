'use strict';

/**
 * Create a sliding/fixed-window per-key rate limiter with periodic stale cleanup.
 */
function createRateLimiter({ windowMs, max, cleanupMs = windowMs }) {
  const hits = new Map();

  setInterval(() => {
    const cutoff = Date.now() - windowMs;
    for (const [key, timestamps] of hits.entries()) {
      const recent = timestamps.filter(t => t > cutoff);
      if (recent.length === 0) hits.delete(key);
      else hits.set(key, recent);
    }
  }, cleanupMs).unref();

  return function isRateLimited(rawKey) {
    const key = typeof rawKey === 'string' && rawKey ? rawKey : 'unknown';
    const now = Date.now();
    const cutoff = now - windowMs;
    const recent = (hits.get(key) || []).filter(t => t > cutoff);
    if (recent.length >= max) {
      hits.set(key, recent);
      return true;
    }
    recent.push(now);
    hits.set(key, recent);
    return false;
  };
}

module.exports = { createRateLimiter };
