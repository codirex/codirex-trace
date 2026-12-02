package org.codirex.trace.viewer.service;

/**
 * Token bucket: allows {@code ratePerSecond} events on average and bursts of up to {@code burst}.
 * Not thread safe; each connection thread owns one.
 */
final class RateLimiter {

    private final double ratePerSecond;
    private final double burst;
    private double tokens;
    private long lastNanos;

    RateLimiter(double ratePerSecond, double burst) {
        this.ratePerSecond = ratePerSecond;
        this.burst = burst;
        this.tokens = burst;
        this.lastNanos = System.nanoTime();
    }

    boolean tryAcquire() {
        long now = System.nanoTime();
        tokens = Math.min(burst, tokens + (now - lastNanos) / 1_000_000_000.0 * ratePerSecond);
        lastNanos = now;
        if (tokens < 1) return false;
        tokens -= 1;
        return true;
    }
}
