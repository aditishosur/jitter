package com.jitter.toxic;

import java.util.concurrent.TimeUnit;

/** Classic token bucket. Not thread-safe: one instance per writer thread. */
public final class TokenBucket {
    @FunctionalInterface public interface Clock { long nanoTime(); }
    @FunctionalInterface public interface Sleeper { void sleepNanos(long nanos) throws InterruptedException; }

    private final double bytesPerNano;
    private final long capacity;
    private final Clock clock;
    private final Sleeper sleeper;
    private double tokens;
    private long lastRefill;

    public TokenBucket(long bytesPerSecond, long capacity) {
        this(bytesPerSecond, capacity, System::nanoTime, TimeUnit.NANOSECONDS::sleep);
    }

    public TokenBucket(long bytesPerSecond, long capacity, Clock clock, Sleeper sleeper) {
        if (bytesPerSecond <= 0 || capacity <= 0) throw new IllegalArgumentException("rate and capacity must be > 0");
        this.bytesPerNano = bytesPerSecond / 1e9;
        this.capacity = capacity;
        this.clock = clock;
        this.sleeper = sleeper;
        this.tokens = capacity;                // start full: allows one burst
        this.lastRefill = clock.nanoTime();
    }

    public long capacity() { return capacity; }

    public void acquire(int bytes) throws InterruptedException {
        if (bytes > capacity) throw new IllegalArgumentException("request of " + bytes + " exceeds capacity " + capacity);
        refill();
        while (tokens < bytes) {
            long waitNanos = (long) Math.ceil((bytes - tokens) / bytesPerNano);
            sleeper.sleepNanos(Math.max(1, waitNanos));
            refill();
        }
        tokens -= bytes;
    }

    private void refill() {
        long now = clock.nanoTime();
        tokens = Math.min(capacity, tokens + (now - lastRefill) * bytesPerNano);
        lastRefill = now;
    }
}
